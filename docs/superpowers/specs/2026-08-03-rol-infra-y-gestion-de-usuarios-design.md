# Rol INFRA y gestión de usuarios

Fecha: 2026-08-03

## Problema

El administrador de infraestructura necesita entrar al panel administrativo y también
a RunQA (la ingesta de corridas desde los escritorios). Hoy no puede:

1. No existe un rol de infraestructura. El enum `UserRole` tiene `QA_LEAD`,
   `QA_ANALYST` y `VIEWER`.
2. Un usuario tiene un solo rol (`User.role` es un campo escalar, no una tabla de
   unión), así que nadie puede alcanzar los permisos de dos áreas a la vez.
3. El panel está clavado a un rol: `LoginScreen.jsx:72` rechaza a todo el que no
   sea `QA_LEAD`.
4. No hay ninguna pantalla ni API de administración de usuarios. Las reglas de
   `/api/users/**` en `SecurityConfig` apuntan a un `UserController` que no existe.

## Estado actual

Tabla `users`, creada por Hibernate con `ddl-auto: update` (no hay migración
versionada para ella):

| columna      | tipo         | notas             |
| ------------ | ------------ | ----------------- |
| `id`         | bigserial    | PK                |
| `username`   | varchar(100) | UNIQUE, NOT NULL  |
| `email`      | varchar(150) | UNIQUE, NOT NULL  |
| `password`   | varchar      | BCrypt            |
| `full_name`  | varchar(100) | NOT NULL          |
| `role`       | varchar      | enum como texto   |
| `active`     | boolean      | NOT NULL          |
| `created_at` | timestamp    |                   |

Autenticación: JWT stateless de 24 h. El subject es el username y **no lleva claim
de roles** — el rol se relee de la BD en cada request vía `QaUserDetailsService` y
se mapea a una única authority `ROLE_<enum>`.

En el despliegue de Render, `DataInitializer` siembra el usuario `admin` con la
contraseña de `ADMIN_PASSWORD` y rol `QA_LEAD` si no existe.

## Decisiones tomadas

- **Jerarquía de roles, no roles múltiples.** La columna `role` sigue teniendo un
  solo valor; `INFRA` hereda los permisos de los demás. Sin cambio de esquema.
- **El panel administrativo es el panel actual** más una sección de Usuarios
  visible solo para `INFRA`.
- **`admin` se promueve a `INFRA`** en la base ya desplegada.
- **Alcance de la gestión de usuarios: listar, crear, activar/desactivar.** No hay
  cambio de rol (YAGNI; se puede agregar después sin rediseñar nada).

## Diseño

### 1. Modelo de roles

`UserRole` pasa a `INFRA, QA_LEAD, QA_ANALYST, VIEWER`. Como está anotado
`@Enumerated(EnumType.STRING)`, el orden de las constantes no importa.

La jerarquía se implementa **expandiendo las authorities en
`QaUserDetailsService`**, no con un bean `RoleHierarchy`:

```
INFRA       -> ROLE_INFRA, ROLE_QA_LEAD, ROLE_QA_ANALYST, ROLE_VIEWER
QA_LEAD     -> ROLE_QA_LEAD, ROLE_QA_ANALYST, ROLE_VIEWER
QA_ANALYST  -> ROLE_QA_ANALYST, ROLE_VIEWER
VIEWER      -> ROLE_VIEWER
```

La relación vive en un método `UserRole.impliedRoles()` — un solo lugar, función
pura, testeable sin levantar el contexto de Spring.

**Por qué no un bean `RoleHierarchy`:** el proyecto usa Spring Boot 3.2.5, o sea
Spring Security 6.2. En esa versión `authorizeHttpRequests` no recoge
automáticamente un bean `RoleHierarchy` (eso llegó en 6.3). Habría que reemplazar
cada regla de `SecurityConfig` por un `WebExpressionAuthorizationManager` cableado
a un `DefaultHttpSecurityExpressionHandler`, y un error ahí falla en silencio con
403. La expansión de authorities da la misma semántica, funciona igual con
`hasRole`, `hasAnyRole` y `@PreAuthorize`, y **ninguna regla futura puede olvidarse
de INFRA**.

Las reglas existentes de `SecurityConfig` para módulos, corridas, archivos y stats
no se tocan (las de `/api/users/**` y `/api/auth/register` sí cambian, ver §3).
Verificación de que la jerarquía es neutra para lo que ya funciona: `QA_LEAD` ya figura explícitamente en
toda regla donde figura `QA_ANALYST`, así que heredar no le da nada nuevo; `VIEWER`
no aparece en ninguna regla. `INFRA` atraviesa todas, incluidas `POST /api/runs` y
`POST /api/sync/**`, que es lo que le da acceso a RunQA.

**Costo conocido:** `@WithMockUser(roles={"INFRA"})` no pasa por el
`UserDetailsService`, así que no expande. Los tests de integración de INFRA deben
listar los cuatro roles, con un comentario que explique por qué. Es una limitación
de los tests, no del runtime: un JWT real siempre pasa por la expansión.

### 2. Autenticación

Sin cambios en el mecanismo: mismo `POST /api/auth/login` con username y
contraseña, mismo JWT de 24 h, mismo `AuthResponse` (el campo `role` sigue siendo
un solo valor, así que el contrato con el frontend no se rompe).

Un arreglo: **`JwtAuthFilter` debe rechazar el token si la cuenta no está
habilitada.** Hoy el filtro construye el `UsernamePasswordAuthenticationToken`
directamente desde el `UserDetails` sin correr los checks de cuenta, así que un
usuario desactivado sigue entrando con su token viejo hasta 24 h. El login sí lo
respeta (`QaUserDetailsService` ya hace `accountLocked(!user.isActive())`), pero
sin este arreglo el botón de desactivar de la sección de Usuarios miente.

### 3. API de usuarios

`UserController` nuevo, en `controller/`, siguiendo el patrón del resto: respuestas
envueltas en `ApiResponse<T>`, errores como `BadRequestException` /
`ResourceNotFoundException` manejados por `GlobalExceptionHandler`.

| endpoint                     | rol     | comportamiento                                                                  |
| ---------------------------- | ------- | ------------------------------------------------------------------------------- |
| `GET /api/users`             | `INFRA` | Lista. Devuelve `id, username, email, fullName, role, active, createdAt`.        |
| `POST /api/users`            | `INFRA` | Alta con rol asignado. Rechaza username o email duplicado con 400.               |
| `PATCH /api/users/{id}/active` | `INFRA` | Baja/alta lógica, cuerpo `{"active": false}`. Rechaza que el usuario autenticado se desactive a sí mismo. |

`UserResponse` es un DTO nuevo en `Dtos.java`. **Nunca expone `password`**, ni
siquiera el hash.

La auto-desactivación se rechaza para que el administrador no pueda dejarse afuera
del panel; se compara el `id` del usuario objetivo contra el username del
`Authentication` en curso.

**`POST /api/auth/register` se elimina.** Su única función pasa a `POST /api/users`.
El frontend no lo usa (`LoginScreen` solo hace login), así que no rompe nada
desplegado. `RegisterRequest` se reemplaza por `CreateUserRequest` con las mismas
validaciones.

Las reglas de `SecurityConfig` para `/api/users/**` pasan de `hasRole("QA_LEAD")` a
`hasRole("INFRA")`, y se agrega la regla de `GET` y `PATCH` que hoy no existen. La
regla de `POST /api/auth/register` se borra junto con el endpoint.

**Cambio de permisos, no solo adición:** el `QA_LEAD` pierde la capacidad de crear
usuarios, que hoy sí tiene. Como el único `QA_LEAD` real en el despliegue es
`admin` y pasa a ser `INFRA`, en la práctica nadie pierde acceso. Queda registrado
porque es una regresión deliberada, aprobada.

### 4. Frontend

Repositorio `Frontend_RasiReport` (es un repo git aparte del backend).

- `LoginScreen.jsx:72` — el candado pasa de `sesion.role !== 'QA_LEAD'` a una lista
  `['INFRA', 'QA_LEAD']`. Analista y viewer siguen viendo el mensaje explicativo en
  vez de un 403 críptico en cada pantalla.
- `src/api/users.js` — cliente nuevo con la forma de `src/api/runs.js`, usando
  `apiFetch` de `client.js` (que ya adjunta el Bearer y emite el evento de sesión
  vencida ante un 401).
- `src/screens/UsersTab.jsx` — tabla de usuarios, formulario de alta, interruptor de
  activo.
- `Sidebar.jsx` — la pestaña "Usuarios" **solo se renderiza si el rol de la sesión
  es `INFRA`**. Esto es solo no mostrar lo que no sirve; la autorización real vive
  en el backend.

### 5. Migración de la base desplegada

`migrations/2026-08-03-rol-infra.sql`, versionado, en la línea del script que ya
existe. No hay Flyway ni Liquibase: **es un paso manual de despliegue**, hay que
correrlo contra la base de Render antes de desplegar el código.

Hace dos cosas, en una transacción:

1. **Recrea el CHECK constraint de `role`.** Hibernate 6 genera
   `check (role in ('QA_LEAD','QA_ANALYST','VIEWER'))` para los enums `STRING`, y
   `ddl-auto: update` no lo altera en una base existente. Sin este paso el `UPDATE`
   a `'INFRA'` falla por violación de integridad — el mismo tipo de trampa que
   documenta la migración de `project_type`. El script lo busca por catálogo
   (`pg_constraint`, porque el nombre es autogenerado), lo dropea si existe, y lo
   recrea con `INFRA` incluido.
2. `UPDATE users SET role = 'INFRA' WHERE username = 'admin'`.

**A verificar contra la base de Render antes de dar el script por bueno:** si ese
constraint existe realmente, y con qué nombre. Depende de cuándo se creó la tabla.
El script se escribe defensivo (drop-si-existe) para funcionar en ambos casos, pero
la verificación confirma que el paso 1 hizo lo que debía.

Verificación posterior sugerida:

```sql
SELECT username, role FROM users WHERE username = 'admin';  -- debe decir INFRA
```

`DataInitializer` pasa a sembrar `admin` con rol `INFRA`, para que un despliegue
nuevo desde cero quede correcto sin correr la migración. No hace falta ninguna
variable de entorno nueva.

### 6. Pruebas

| qué | dónde |
| --- | --- |
| `UserRole.impliedRoles()` devuelve la expansión correcta para los cuatro roles | test unitario nuevo |
| INFRA alcanza `POST /api/runs` y `POST /api/sync/**` (acceso a RunQA) | `SecurityRulesTest` |
| INFRA alcanza `GET/POST /api/users`; QA_LEAD recibe 403; analista 403; anónimo rechazado | `SecurityRulesTest` |
| Los dos tests de `/api/auth/register` se reemplazan por sus equivalentes de `/api/users` | `SecurityRulesTest` |
| La lista de usuarios no incluye el campo `password` | `UserControllerTest` (nuevo) |
| Crear con username o email duplicado devuelve 400 | `UserControllerTest` |
| Desactivarse a sí mismo se rechaza | `UserControllerTest` |
| Un JWT válido de un usuario desactivado es rechazado | test de `JwtAuthFilter` |
| `DataInitializer` siembra `admin` con rol `INFRA` | `DataInitializerTest` (se actualiza) |

## Fuera de alcance

- Cambiar el rol de un usuario existente por API (se hace por SQL si hace falta).
- Restablecer contraseñas.
- Autenticación federada (Google, SSO corporativo, LDAP).
- Credenciales de servicio distintas para los escritorios RunQA.
- Un panel separado de infraestructura (salud del despliegue, logs, configuración).
