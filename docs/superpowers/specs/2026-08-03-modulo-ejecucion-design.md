# Módulo Ejecución: calendario de programación y notificaciones

Fecha: 2026-08-03

## Problema

Hoy el líder de QA asigna verbalmente (o fuera del sistema) qué QA debe correr qué
pruebas y con qué frecuencia — por ejemplo, "Pepito ejecuta el módulo de login todas
las semanas". No hay:

1. Ningún lugar donde programar esas recurrencias (semanal, mensual, fecha puntual,
   cada N días).
2. Ninguna notificación que le recuerde al QA asignado que le toca ejecutar.
3. Ninguna forma de saber, sin preguntar, si una ejecución programada se cumplió a
   tiempo, se cumplió tarde, o no se cumplió.

## Estado actual (piezas que este módulo reutiliza)

- **`TestRun`** ya guarda `project` (obligatorio) y `user` (opcional, resuelto por
  username en `IngestService.ingestRun`) — es el registro real de que alguien
  ejecutó pruebas. Este módulo no reemplaza ese flujo; se engancha a él.
- **`TestRun` no tiene un módulo único** — los resultados individuales sí se agrupan
  por `QaModule` vía `TestResult`, pero la corrida completa no. Esto limita el
  emparejamiento automático a nivel proyecto+usuario (ver más abajo).
- **Jerarquía de roles** (`UserRole.impliedRoles()`): `INFRA` hereda todo lo de
  `QA_LEAD`, que hereda todo lo de `QA_ANALYST`, que hereda `VIEWER`. Las reglas de
  `SecurityConfig` solo necesitan nombrar el rol más bajo que alcanza el permiso
  (p. ej. `hasRole('QA_LEAD')` ya cubre a `INFRA`).
- **No hay scheduling ni envío de correo** en el proyecto (`pom.xml` no tiene
  `spring-boot-starter-mail` ni `@EnableScheduling` en ningún lado).
- **Frontend sin router**: la navegación es por `tab` en `AppContext`, y
  `Sidebar.jsx` decide qué pestañas mostrar según el rol. `theme.js` ya define
  verde/naranja/rojo semánticos (`C.done`, `C.inProgress`, `C.repair`) que este
  módulo reutiliza en vez de inventar una paleta nueva.

## Decisiones tomadas

- **Es un recordatorio con seguimiento de cumplimiento, no un disparador
  automático.** El sistema nunca ejecuta pruebas por sí mismo; notifica, y detecta
  el cumplimiento cuando llega el `TestRun` real por el flujo de ingesta existente.
- **Notificaciones solo dentro del panel.** Sin correo: no hay que agregar
  infraestructura SMTP nueva.
- **Recurrencia:** fecha única, semanal (uno o varios días de la semana), mensual
  (día fijo del mes) y cada N días.
- **Cada ejecución programada se asocia a un Proyecto** (obligatorio) y
  **opcionalmente a un Módulo** (el módulo es informativo; ver limitación de
  emparejamiento más abajo).
- **El emparejamiento es por proyecto + usuario asignado**, tomando la ocurrencia
  pendiente más antigua. No se usa el módulo para decidir el emparejamiento porque
  `TestRun` no lo tiene.
- **Quién programa:** `QA_LEAD` e `INFRA` (mismo criterio que borrar módulos hoy).
  `QA_ANALYST` y `VIEWER` ven el calendario en modo lectura y reciben sus propias
  notificaciones.
- **Las ocurrencias pasadas no se reescriben.** Si el líder reasigna un schedule,
  el historial ya generado conserva el asignado/proyecto/módulo originales.
- **Fuera de alcance (YAGNI):** correo, feriados/fines de semana especiales,
  reasignar una sola ocurrencia (se edita el schedule completo), disparo
  automático de pruebas.

## Diseño

### 1. Modelo de datos

**`ExecutionSchedule`** — la receta recurrente:

| columna            | tipo                              | notas                                        |
| ------------------ | ---------------------------------- | --------------------------------------------- |
| `id`                | bigserial                          | PK                                             |
| `project_id`        | FK `projects`, NOT NULL            |                                                 |
| `module_id`         | FK `qa_modules`, nullable          | informativo, no participa del emparejamiento   |
| `assigned_to`       | FK `users`, NOT NULL                | quién debe ejecutar                            |
| `title`             | varchar(150), NOT NULL              |                                                 |
| `notes`             | varchar(500), nullable              |                                                 |
| `recurrence_type`   | enum `ONCE, WEEKLY, MONTHLY, CUSTOM_INTERVAL` |                                     |
| `weekdays`          | tabla de unión (`@ElementCollection<DayOfWeek>`) | solo para `WEEKLY`             |
| `day_of_month`      | int, nullable                       | solo para `MONTHLY`; si el mes es más corto, se usa su último día |
| `interval_days`     | int, nullable                       | solo para `CUSTOM_INTERVAL`                    |
| `start_date`        | date, NOT NULL                      | para `ONCE` es la fecha de la única ocurrencia |
| `end_date`          | date, nullable                      | null = indefinido (acotado por la ventana móvil de generación) |
| `active`            | boolean, NOT NULL, default true     | pausar sin borrar historial                    |
| `created_by`        | FK `users`                          |                                                 |
| `created_at`, `updated_at` | timestamp                     |                                                 |

**`ExecutionOccurrence`** — una fila por fecha concreta, generada a partir del
schedule. Copia (no referencia en vivo) el proyecto/módulo/asignado al momento de
generarse, para que editar el schedule después no reescriba el historial:

| columna              | tipo                                            | notas |
| -------------------- | ------------------------------------------------ | ----- |
| `id`                  | bigserial                                          | PK |
| `schedule_id`         | FK `execution_schedules`, NOT NULL                 | |
| `due_date`            | date, NOT NULL                                      | UNIQUE junto con `schedule_id` |
| `project_id`, `module_id`, `assigned_to` | FKs, copiados del schedule al generar | módulo nullable |
| `status`              | enum `SCHEDULED, ON_TIME, LATE, OVERDUE, CANCELLED` | |
| `fulfilled_by_run_id` | FK `test_runs`, nullable                            | quién la cerró |
| `fulfilled_at`        | timestamp, nullable                                 | |
| `notified_due_at`     | timestamp, nullable                                 | dedupe del recordatorio "vence hoy" |
| `notified_overdue_at` | timestamp, nullable                                 | dedupe de la notificación de atraso |

**`Notification`**:

| columna       | tipo                                         | notas |
| ------------- | ---------------------------------------------- | ----- |
| `id`           | bigserial                                        | PK |
| `recipient_id` | FK `users`, NOT NULL                             | |
| `type`         | enum `EXECUTION_DUE_TODAY, EXECUTION_OVERDUE`    | |
| `title`, `message` | varchar / text                              | |
| `occurrence_id`| FK `execution_occurrences`, nullable             | link de vuelta al calendario |
| `read`         | boolean, NOT NULL, default false                 | |
| `created_at`   | timestamp                                        | |

Como el resto del proyecto, las tablas las crea Hibernate (`ddl-auto: update`); se
agrega igual un archivo en `migrations/` solo como documentación, siguiendo la
convención ya usada para `users`.

### 2. Generación de ocurrencias

Al crear o editar un `ExecutionSchedule` activo, el servicio genera de inmediato
las ocurrencias dentro de una **ventana móvil de 90 días** (acotada por `end_date`
si existe), para que el calendario las muestre sin esperar al job nocturno.

Al **editar** un schedule (cambia asignado, recurrencia, proyecto, etc.):
solo se regeneran las ocurrencias futuras que sigan en `SCHEDULED` (no vencidas,
no cumplidas). Las que ya están `ON_TIME`, `LATE` u `OVERDUE` quedan intactas —
son historial.

Al **desactivar** o **borrar** un schedule: sus ocurrencias futuras en `SCHEDULED`
pasan a `CANCELLED` (no se borran, para no perder el rastro de qué se programó).

### 3. El job diario

`SchedulingConfig` habilita `@EnableScheduling`. Un `ExecutionSweepJob` corre una
vez al día (`@Scheduled(cron = "0 5 0 * * *", zone = "America/Bogota")`, configurable
por `app.timezone`) y hace, en orden:

1. **Extender la ventana**: por cada schedule recurrente activo, generar las
   ocurrencias que falten hasta completar los próximos 90 días.
2. **Marcar atrasos**: toda ocurrencia con `due_date < hoy` y `status = SCHEDULED`
   pasa a `OVERDUE`; se crea una `Notification` tipo `EXECUTION_OVERDUE` para el
   asignado **y** para quien creó el schedule (`created_by`), y se sella
   `notified_overdue_at`.
3. **Recordar lo de hoy**: toda ocurrencia con `due_date = hoy` y
   `status = SCHEDULED` genera una `Notification` tipo `EXECUTION_DUE_TODAY` para
   el asignado (una sola vez, vía `notified_due_at`).

### 4. Emparejamiento con `TestRun` (cumplimiento)

En `IngestService.ingestRun()`, después de guardar el `TestRun`, un nuevo
`ExecutionMatchingService.tryFulfill(testRun)`:

1. Si `testRun.user` es null, no hace nada (no hay a quién atribuirle la corrida).
2. Busca la ocurrencia con `status IN (SCHEDULED, OVERDUE)`,
   `assigned_to = testRun.user`, `project_id = testRun.project`, ordenada por
   `due_date` ascendente — la más antigua pendiente.
3. Si existe: `fulfilled_by_run_id = testRun.id`, `fulfilled_at = ahora`, y
   `status = ON_TIME` si `testRun` llegó el mismo día que `due_date` o antes,
   `status = LATE` si llegó después.

Un `TestRun` cierra como máximo una ocurrencia (la más antigua pendiente). Si el QA
corre varias veces el mismo día, solo la primera corrida ingerida la cierra; las
siguientes quedan como corridas normales sin vincular.

### 5. API

Todo bajo JWT existente. Reglas nuevas en `SecurityConfig` (siguiendo el patrón de
módulos: `INFRA` alcanza todo por herencia de roles):

```
GET    /api/executions/**              authenticated
POST   /api/executions                 hasRole('QA_LEAD')
PUT    /api/executions/{id}            hasRole('QA_LEAD')
PATCH  /api/executions/{id}/active     hasRole('QA_LEAD')
DELETE /api/executions/{id}            hasRole('QA_LEAD')
/api/notifications/**                  authenticated (cada quien ve/marca las suyas)
```

Endpoints:

- `POST /api/executions` — crea schedule + genera ocurrencias iniciales.
- `GET /api/executions` — lista schedules (filtro opcional por proyecto/asignado).
- `PUT /api/executions/{id}` — edita schedule y regenera ocurrencias futuras.
- `PATCH /api/executions/{id}/active` — pausa/reanuda.
- `DELETE /api/executions/{id}` — borra el schedule, cancela ocurrencias futuras.
- `GET /api/executions/occurrences?from=YYYY-MM-DD&to=YYYY-MM-DD` — datos del
  calendario para un rango (vista mensual del frontend). Devuelve proyecto, módulo,
  asignado, estado y (si está cumplida) un resumen del `TestRun` vinculado.
- `GET /api/notifications?unreadOnly=` — notificaciones del usuario autenticado.
- `PATCH /api/notifications/{id}/read` y `PATCH /api/notifications/read-all`.

Sigue el patrón `Controller → Service (interfaz) → ServiceImpl → Repository`,
`ApiResponse<T>` como envoltorio, y DTOs como clases estáticas dentro de `Dtos.java`
(`ScheduleCreateRequest`, `ScheduleUpdateRequest`, `ScheduleView`, `OccurrenceView`,
`NotificationView`).

### 6. Frontend

**Nueva pestaña "Ejecución"** en `Sidebar.jsx` (ícono calendario nuevo en
`Icon.jsx`), visible para todo autenticado — `puedeProgramarEjecuciones(role)` en
`auth/access.js` (true para `INFRA`/`QA_LEAD`) controla si se muestran los
controles de crear/editar/borrar; el resto ve el calendario en solo lectura.

**Calendario mensual grande** (`ExecutionTab.jsx`, grilla 7×N con navegación
mes anterior/siguiente): cada celda de día lista chips de ocurrencias con
iniciales del asignado y color según estado:

| Estado | Color |
| --- | --- |
| `SCHEDULED` | `C.erp` (azul, neutro) |
| `ON_TIME` | `C.done` (verde) |
| `LATE` | `C.inProgress` (naranja) |
| `OVERDUE` | `C.repair` (rojo) |

Click en un día abre un panel lateral con el detalle de esa fecha y (si aplica)
el botón "+ Nueva ejecución" que abre un modal: proyecto, módulo (filtrado por
proyecto), asignado, título, tipo de recurrencia con campos condicionales
(checkboxes de día de semana / número de día del mes / número de intervalo),
fecha de inicio y fin opcional.

**Campana de notificaciones** en `TopBar.jsx`: contador de no leídas, dropdown con
las últimas notificaciones; click marca como leída y navega a la pestaña Ejecución
en la fecha correspondiente.

Nuevos clientes API: `src/api/executions.js`, `src/api/notifications.js`, siguiendo
el patrón de `api/users.js` (funciones delgadas sobre `apiFetch`).

### 7. Pruebas

- **Generación de ocurrencias**: cada tipo de recurrencia (semanal con varios días,
  mensual con clamping de fin de mes, intervalo personalizado, única vez),
  respetando `end_date` y la ventana de 90 días.
- **`ExecutionSweepJob`**: transición `SCHEDULED → OVERDUE` con notificación,
  idempotencia (no duplica notificación si corre dos veces el mismo día).
- **`ExecutionMatchingService`**: elige la ocurrencia más antigua pendiente,
  clasifica `ON_TIME` vs `LATE` correctamente, ignora `TestRun` sin usuario.
- **Seguridad**: igual que `ModuleController`, con `@WithMockUser(roles = {...})`
  explícito por rol (no hay expansión de jerarquía en los tests, según nota ya
  documentada en `CLAUDE.md`).
