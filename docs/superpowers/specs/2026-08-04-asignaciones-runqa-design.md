# Asignaciones y notificaciones en RunQA

**Fecha:** 2026-08-04  
**Estado:** aprobado para planificación

## Objetivo

Infraestructura necesita programar y controlar las pruebas desde el panel web. El
QA debe conocer sus asignaciones desde RunQA, consultar los días programados en
un calendario y recibir recordatorios sin depender del panel web.

La entrega también simplifica el arranque de RunQA: conserva el inicio de sesión
y las actualizaciones automáticas, pero elimina la pantalla que verifica Node.js
y npm y ofrece descargarlos.

## Alcance

La solución abarca tres aplicaciones:

- `ReportRas_Backe`: permisos, asignaciones, ocurrencias y notificaciones.
- `Frontend_RasiReport`: calendario de control y formulario de asignación de
  Infraestructura.
- `Qa_test_ejec/electron-app`: campana, calendario personal y avisos nativos.

Quedan fuera de esta entrega:

- iniciar o preseleccionar pruebas desde una asignación;
- correo electrónico o mensajería externa;
- ejecutar RunQA permanentemente en segundo plano;
- aplicación móvil;
- incrustar o abrir el panel web desde Electron.

## Roles y permisos

El sistema tendrá temporalmente dos roles:

| Rol | Responsabilidad |
| --- | --- |
| `INFRA` | Administra usuarios y crea, modifica, cancela o reactiva asignaciones. Puede consultar el calendario completo. |
| `QA` | Ejecuta y sincroniza pruebas. Sólo consulta sus propias asignaciones y notificaciones. |

Se eliminan `QA_LEAD`, `QA_ANALYST` y `VIEWER` del modelo de roles. La base actual
sólo contiene dos usuarios: se conserva el usuario `INFRA` y el otro usuario se
migra a `QA`.

Los permisos que antes pertenecían exclusivamente a `QA_LEAD`, como administrar
programaciones o eliminar módulos, pasan a `INFRA`. Los permisos operativos de
`QA_ANALYST`, como ejecutar y sincronizar pruebas, pasan a `QA`. `INFRA` conserva
la capacidad operativa que necesita por su jerarquía sobre `QA`.

Después de desplegar la migración, ambos clientes exigirán un nuevo inicio de
sesión si encuentran un rol eliminado guardado localmente. Así obtienen el rol
nuevo y no toman decisiones de interfaz usando `QA_LEAD`, `QA_ANALYST` o
`VIEWER` almacenados antes del cambio.

La autorización no dependerá de ocultar controles en las interfaces:

- crear, reemplazar, pausar o reactivar una programación requiere `INFRA`;
- la lista de usuarios asignables requiere `INFRA` y sólo devuelve usuarios
  activos con rol `QA`;
- al consultar programaciones u ocurrencias, `INFRA` recibe todo y `QA` recibe
  únicamente registros cuyo destinatario sea el usuario autenticado;
- `/api/notifications/**` sigue operando exclusivamente sobre el destinatario
  autenticado.

El backend aplicará el filtro personal aunque el QA manipule parámetros o llame
los endpoints por fuera de RunQA.

## Modelo de asignaciones

`ExecutionSchedule` continúa siendo la definición de una asignación y
`ExecutionOccurrence` representa cada día materializado en el calendario. Se
mantienen los estados existentes de ocurrencia:

- `SCHEDULED`: programada y pendiente;
- `ON_TIME`: completada en la fecha asignada o antes;
- `LATE`: completada después de la fecha asignada;
- `OVERDUE`: vencida sin una corrida que la cumpla;
- `CANCELLED`: cancelada por Infraestructura.

Las ocurrencias canceladas no se eliminan. Permanecen consultables para conservar
la trazabilidad del cambio y para que una notificación de cancelación pueda abrir
el día que fue afectado.

Para una programación recurrente, el calendario muestra cada ocurrencia
materializada. Una actualización regenera únicamente el futuro según las reglas
actuales del módulo de Ejecución y conserva el historial cerrado.

## API y aislamiento de datos

Se reutilizan las rutas actuales de ejecución y notificaciones. Los endpoints de
lectura de asignaciones se vuelven sensibles al rol y al usuario autenticado:

```text
GET /api/executions
GET /api/executions/occurrences?from=YYYY-MM-DD&to=YYYY-MM-DD
GET /api/executions/projects
GET /api/executions/assignable-users
POST /api/executions
PUT /api/executions/{id}
PATCH /api/executions/{id}/active

GET /api/notifications?unreadOnly=false
PATCH /api/notifications/{id}/read
PATCH /api/notifications/read-all
```

`GET /api/executions` y `GET /api/executions/occurrences` devolverán todos los
registros a `INFRA` y sólo los propios a `QA`. Proyectos y usuarios asignables son
datos necesarios para crear programaciones y, por tanto, se restringen a
`INFRA`. Las mutaciones también se restringen a `INFRA`.

No se enviará el JWT al renderer de Electron. El proceso principal seguirá
leyendo la sesión cifrada y hará las peticiones al backend mediante métodos
específicos del cliente HTTP, expuestos al renderer por IPC y `preload.js`.

## Notificaciones persistentes

Las notificaciones internas son el registro confiable de lo sucedido. Se añaden
tipos para representar el ciclo de una asignación:

- `EXECUTION_ASSIGNED`;
- `EXECUTION_UPDATED`;
- `EXECUTION_REMOVED`, cuando una reasignación retira el trabajo al QA anterior;
- `EXECUTION_CANCELLED`;
- `EXECUTION_REACTIVATED`;
- `EXECUTION_DUE_TODAY`;
- `EXECUTION_OVERDUE`.

Además de la referencia opcional a una ocurrencia, `Notification` tendrá una
referencia a la programación y una fecha de destino. La fecha permite navegar al
calendario aun cuando la notificación represente un cambio de programación. Para
una asignación nueva o modificada se usa el primer día futuro afectado; para una
cancelación se conserva el primer día cancelado afectado. Si el trabajo cambia de
QA, el aviso del destinatario anterior conserva su primera fecha pendiente previa
al cambio y el aviso del nuevo destinatario apunta a la primera fecha nueva.

Las reglas de creación son:

1. Al crear una programación, el QA asignado recibe `EXECUTION_ASSIGNED`.
2. Al cambiar fechas, proyecto, módulo, título u observaciones, el QA actual
   recibe `EXECUTION_UPDATED`.
3. Si cambia el QA, el destinatario anterior recibe `EXECUTION_REMOVED` y el
   nuevo recibe `EXECUTION_ASSIGNED`.
4. Al pausar una programación, el QA recibe `EXECUTION_CANCELLED`.
5. Al reactivarla, recibe `EXECUTION_REACTIVATED`.
6. El barrido diario conserva `EXECUTION_DUE_TODAY` y `EXECUTION_OVERDUE`.
7. Los atrasos también se notifican al usuario `INFRA` que creó la programación,
   salvo que sea el mismo destinatario.

Una petición de actualización que no cambia ningún campo funcional no crea una
notificación. El servicio compara el estado anterior y el nuevo para evitar
avisos producidos sólo por guardar el mismo formulario nuevamente.

La creación o modificación de una programación y sus notificaciones se realiza
en la misma transacción. Los campos de deduplicación de las ocurrencias evitan
repetir recordatorios diarios y atrasos.

## Avisos nativos

La campana interna muestra todos los tipos anteriores. Los avisos nativos de
Windows se limitan deliberadamente a dos momentos para evitar ruido:

1. cuando el trabajo es asignado al QA (`EXECUTION_ASSIGNED`);
2. cuando llega el día de ejecutarlo (`EXECUTION_DUE_TODAY`).

Los cambios, cancelaciones, reactivaciones y atrasos actualizan la campana, pero
no abren un aviso nativo.

En una asignación no recurrente se producen, como máximo, esos dos avisos
nativos. En una programación recurrente hay un aviso inicial de asignación y un
recordatorio nativo por cada día de ejecución materializado.

El proceso principal de Electron usa `Notification` de Electron y verifica que
la plataforma lo soporte. Guarda localmente los identificadores ya mostrados
para que reiniciar, recuperar el foco o repetir una consulta no duplique avisos.
Si RunQA estaba cerrado, la notificación permanece en el backend y se presenta
al volver a iniciar sesión. Si el sistema operativo no admite avisos, la campana
sigue funcionando.

## Experiencia en RunQA

### Navegación

Se agrega **Asignaciones** al menú lateral. La pantalla debe poder abrirse aunque
no haya un repositorio local o un perfil de ejecución configurado; esos requisitos
pertenecen a las pantallas de pruebas, no al calendario remoto.

La vista contiene:

- encabezado de mes, mes anterior, mes siguiente y regreso a hoy;
- cuadrícula mensual con indicadores en días asignados;
- colores o etiquetas para programada, completada, atrasada y cancelada;
- panel de detalle del día seleccionado;
- proyecto, módulo, título, estado y observaciones de cada ocurrencia;
- carga, estado vacío, error de red y acción de reintento.

Por ahora, el detalle es informativo. No cambia de proyecto, no selecciona un
módulo y no inicia pruebas.

### Campana

La barra de RunQA incorpora una campana con contador de no leídas y un panel con
las notificaciones más recientes. Permite marcar una o todas como leídas.

Al pulsar una notificación con fecha de destino:

1. se marca como leída;
2. se abre **Asignaciones**;
3. el calendario navega al mes correspondiente;
4. queda seleccionado el día indicado y se muestra su detalle.

RunQA actualiza notificaciones y calendario al completar el inicio de sesión, al
recuperar el foco y periódicamente mientras permanezca abierto. Un fallo temporal
no bloquea las pruebas locales ni genera diálogos repetitivos.

## Panel web de Infraestructura

El calendario ya implementado continúa siendo la pantalla de control de
Infraestructura. Se ajustan sus comprobaciones de rol para que:

- sólo `INFRA` vea y use el formulario de programación;
- `INFRA` vea todos los QAs y todas las ocurrencias;
- las respuestas 403 se presenten sin dejar controles aparentando estar
  habilitados;
- el cambio a los dos roles no deje referencias a `QA_LEAD`, `QA_ANALYST` o
  `VIEWER` en navegación, usuarios o permisos.

El QA puede autenticarse técnicamente donde el backend lo permita, pero el flujo
operativo definido para consultar asignaciones es RunQA.

## Arranque de RunQA

Se elimina el bloqueo previo al login que llama `ensureRuntime()` y presenta
“Verificando Node.js y npm”. También se retiran:

- los métodos `checkRuntime` y `openNodeDownload` del puente de preload;
- los handlers IPC `runtime:check` y `runtime:openNodeDownload`;
- el import usado únicamente para esa verificación;
- la pantalla, botón de descarga y estilos que queden sin uso;
- los tests exclusivos de la pasarela eliminada.

El arranque queda así:

1. se configura la ventana y el actualizador de RunQA;
2. se recupera la sesión del backend;
3. se muestra el login si no hay una sesión válida;
4. con una sesión válida se cargan asignaciones, notificaciones y las funciones
   locales existentes.

No se eliminan el login, `electron-updater`, el indicador de nuevas versiones ni
la actualización Git de los repositorios de pruebas. Esas funciones son
independientes de la pasarela de Node/npm.

## Manejo de errores

- Una respuesta 401 invalida la sesión, detiene el sondeo y devuelve al login.
- Una respuesta 403 no se reintenta y se presenta como falta de permiso.
- Un error de red conserva lo ya visible durante la sesión, muestra una acción de
  reintento en **Asignaciones** y deja operativas las pruebas locales.
- Un error al marcar una notificación conserva su estado anterior para no fingir
  que fue leída.
- Un fallo de `Notification` nativo se registra sin afectar la campana.
- Las consultas periódicas no se solapan y se cancelan al cerrar sesión.

No se agrega caché persistente del calendario en esta entrega. El backend sigue
siendo la fuente de verdad y la interfaz explica cuándo no pudo actualizarse.

## Verificación

### Backend

- migración de los dos usuarios y rechazo de los roles eliminados;
- matriz de permisos `INFRA`/`QA`;
- aislamiento de programaciones y ocurrencias por usuario QA;
- creación de notificaciones al asignar, actualizar, reasignar, cancelar y
  reactivar;
- deduplicación de vencimiento y recordatorio del día;
- fecha y programación de destino correctas;
- transacción: no queda una asignación sin su aviso cuando falla la escritura.

### Panel web

- sólo `INFRA` ve controles de programación;
- los formularios siguen creando y modificando asignaciones;
- el calendario completo y los estados conservan su comportamiento;
- no quedan comprobaciones de los roles eliminados.

### RunQA

- cliente HTTP autenticado para ocurrencias y notificaciones;
- IPC y preload no exponen el JWT;
- calendario mensual, cambio de mes, selección de día y estados;
- campana, contador y marcado de leídas;
- navegación de una notificación a su fecha;
- sondeo sin solapamiento y recuperación al enfocar;
- deduplicación persistente de avisos nativos;
- avisos nativos únicamente para `EXECUTION_ASSIGNED` y
  `EXECUTION_DUE_TODAY`;
- arranque sin verificación ni descarga de Node/npm;
- login y actualizador sin regresiones.

### Flujo de aceptación

1. Infra inicia sesión en el panel web y asigna una fecha al QA.
2. RunQA recibe la notificación interna y el primer aviso nativo.
3. El QA pulsa el aviso y ve el día seleccionado en **Asignaciones**.
4. Infra modifica la fecha; el QA ve el cambio en la campana y en el calendario,
   sin un aviso nativo adicional.
5. Al llegar la nueva fecha, se genera el segundo aviso nativo y el recordatorio
   interno.
6. Infra cancela o reactiva y el QA ve la trazabilidad en la campana y el estado
   del calendario.
7. RunQA se reinicia y no repite avisos nativos ya mostrados.
8. RunQA abre directamente al login o a la sesión guardada, sin pasarela de
   Node/npm.
