# QA Reports Backend 

Backend REST API construido con **Spring Boot 3.2** + **PostgreSQL** + **JWT** + **Google Drive API**.

---

## Requisitos

| Herramienta | Versión mínima |
|-------------|---------------|
| Java        | 17            |
| Maven       | 3.9           |
| PostgreSQL  | 14+           |

---

## Configuración inicial

### 1. Base de datos PostgreSQL

```sql
CREATE DATABASE qa_reports_db;
CREATE USER qa_user WITH PASSWORD 'tu_password';
GRANT ALL PRIVILEGES ON DATABASE qa_reports_db TO qa_user;
```

### 2. Variables de entorno

Crea un archivo `.env` o configura variables del sistema:

```env
DB_USERNAME=qa_user
DB_PASSWORD=tu_password
JWT_SECRET=una-cadena-secreta-muy-larga-minimo-32-chars
ADMIN_PASSWORD=la-que-elijas-para-el-usuario-admin
GOOGLE_CREDENTIALS_PATH=classpath:google-credentials.json
GOOGLE_DRIVE_ROOT_FOLDER_ID=id-de-tu-carpeta-en-drive
CORS_ORIGINS=http://localhost:3000
```

### 3. Google Drive API

1. Ve a [Google Cloud Console](https://console.cloud.google.com/)
2. Crea un proyecto → Habilita **Google Drive API**
3. Crea una **Service Account** → Descarga el JSON de credenciales
4. Renombra el JSON a `google-credentials.json`
5. Cópialo a `src/main/resources/`
6. En Google Drive, crea una carpeta raíz para QA y compártela con el email de la Service Account

---

## Ejecutar

```bash
# Compilar y ejecutar
mvn spring-boot:run

# Solo compilar
mvn clean package -DskipTests

# Ejecutar el JAR
java -jar target/qa-reports-1.0.0.jar
```

El servidor arranca en `http://localhost:8080`

**Usuario inicial creado automáticamente:**
- Usuario: `admin`
- Contraseña: la de la variable de entorno `ADMIN_PASSWORD` (obligatoria, sin valor por defecto: si falta, la app no arranca)
- Rol: `INFRA`

---

## Endpoints API

### Autenticación

| Método | Ruta | Descripción |
|--------|------|-------------|
| POST | `/api/auth/login` | Login → devuelve JWT |

> El alta de usuarios ya no vive acá: `POST /api/auth/register` fue eliminado y lo reemplaza `POST /api/users`, restringido a `INFRA`. Ver [Usuarios](#usuarios).

**Login request:**
```json
{
  "username": "admin",
  "password": "la-de-ADMIN_PASSWORD"
}
```

**Login response:**
```json
{
  "success": true,
  "data": {
    "token": "eyJhbGci...",
    "username": "admin",
    "fullName": "Administrador de Infraestructura",
    "role": "INFRA",
    "type": "Bearer"
  }
}
```

**Errores del login:**

| Código | Cuándo | `message` |
|--------|--------|-----------|
| 401 | Usuario o contraseña incorrectos | `Credenciales incorrectas` |
| 403 | La cuenta está desactivada (`active = false`) | `Tu usuario está desactivado. Contactá a infraestructura.` |

---

### Usuarios

> Todos requieren header: `Authorization: Bearer {token}` y **rol `INFRA`**. Cualquier otro rol autenticado recibe `403`; sin token, `401`.

| Método | Ruta | Descripción | Roles |
|--------|------|-------------|-------|
| GET | `/api/users` | Listar todas las cuentas | INFRA |
| POST | `/api/users` | Crear una cuenta | INFRA |
| PATCH | `/api/users/{id}/active` | Activar o desactivar una cuenta | INFRA |

**Crear usuario:**
```json
{
  "username": "carla",
  "email": "carla@royalnet.com",
  "password": "Password1!",
  "fullName": "Carla QA",
  "role": "QA_ANALYST"
}
```

`role` es opcional y por defecto queda en `QA_ANALYST`. La contraseña se guarda con BCrypt y **ninguna respuesta la devuelve**. El usuario nace con `active = true`.

**Respuesta (igual en los tres endpoints, `data` es una lista en el GET):**
```json
{
  "success": true,
  "message": "Usuario creado correctamente",
  "data": {
    "id": 4,
    "username": "carla",
    "email": "carla@royalnet.com",
    "fullName": "Carla QA",
    "role": "QA_ANALYST",
    "active": true,
    "createdAt": "2026-08-03T10:12:00"
  }
}
```

**Activar / desactivar:**
```json
{
  "active": false
}
```

Desactivar corta el acceso de inmediato: el JWT que la cuenta ya tenía deja de servir sin esperar a que venza, y su próximo login responde `403`.

**Errores:**

| Código | Cuándo | `message` |
|--------|--------|-----------|
| 400 | Username o email ya usados | `El nombre de usuario ya existe` / `El email ya está registrado` |
| 400 | Intento de desactivarse a uno mismo | `No podés desactivar tu propio usuario` |
| 404 | El `id` no existe | `Usuario no encontrado: {id}` |

---

### Módulos

> Todos requieren header: `Authorization: Bearer {token}`

| Método | Ruta | Descripción | Roles |
|--------|------|-------------|-------|
| GET | `/api/modules?project=ERP` | Listar módulos por proyecto | Todos |
| GET | `/api/modules?project=MEDICAL&status=IN_PROGRESS` | Filtrar por estado | Todos |
| GET | `/api/modules/{id}` | Detalle con archivos | Todos |
| POST | `/api/modules` | Crear módulo | QA_LEAD, QA_ANALYST |
| PUT | `/api/modules/{id}` | Actualizar módulo | QA_LEAD, QA_ANALYST |
| PATCH | `/api/modules/{id}/status` | Cambiar solo el estado | QA_LEAD, QA_ANALYST |
| DELETE | `/api/modules/{id}` | Eliminar módulo | QA_LEAD |
| GET | `/api/modules/stats?project=ERP` | Estadísticas del proyecto | Todos |

**Crear módulo:**
```json
{
  "name": "Autenticación",
  "description": "Pruebas E2E del flujo de login",
  "projectType": "ERP",
  "status": "IN_PROGRESS",
  "coverage": 70,
  "assignee": "Nelson M."
}
```

**Cambiar estado:**
```json
{
  "status": "DONE"
}
```

**Valores de `status`:**
- `NOT_STARTED` — No iniciada
- `IN_PROGRESS` — En proceso
- `DONE` — Terminado
- `IN_REPAIR` — Módulo en reparación
- `VERIFIED` — Verificado y terminado

**Valores de `projectType`:**
- `ERP` — ERP Comercial (rasierp-e2e)
- `MEDICAL` — Medical (medical-e2e)

---

### Archivos / Grabaciones Playwright

| Método | Ruta | Descripción | Roles |
|--------|------|-------------|-------|
| POST | `/api/modules/{id}/files` | Subir `.webm`/`.mp4` a Drive | QA_LEAD, QA_ANALYST |
| DELETE | `/api/modules/{id}/files/{fileId}` | Eliminar archivo | QA_LEAD |

**Subir archivo (multipart/form-data):**
```bash
curl -X POST http://localhost:8080/api/modules/1/files \
  -H "Authorization: Bearer TOKEN" \
  -F "file=@login_test.webm"
```

**Respuesta:**
```json
{
  "success": true,
  "data": {
    "id": 1,
    "originalName": "login_test.webm",
    "mimeType": "video/webm",
    "sizeBytes": 2457600,
    "driveFileId": "1BxiMVs...",
    "driveViewUrl": "https://drive.google.com/file/d/...",
    "uploadedBy": "Nelson M.",
    "uploadedAt": "2026-05-05T10:30:00"
  }
}
```

---

## Integración con n8n (opcional)

Para automatizar la subida de grabaciones desde Playwright:

1. En n8n, crea un workflow con trigger **Webhook**
2. El endpoint Playwright llama al webhook al terminar la prueba
3. n8n hace un `POST /api/modules/{id}/files` con el JWT guardado como credencial

**Ejemplo de payload del webhook:**
```json
{
  "moduleId": 3,
  "filePath": "test-results/login-test.webm",
  "projectType": "ERP"
}
```

---

## Roles y permisos

Los roles son jerárquicos: `INFRA` → `QA_LEAD` → `QA_ANALYST` → `VIEWER`. Cada
usuario tiene **un solo** rol en la base; la jerarquía se expande al autenticarse,
así que `INFRA` puede todo lo del líder de QA —incluida la ingesta desde los
escritorios RunQA— más la gestión de usuarios.

| Acción | INFRA | QA_LEAD | QA_ANALYST | VIEWER |
|--------|-------|---------|------------|--------|
| Ver módulos | ✅ | ✅ | ✅ | ✅ |
| Crear módulo | ✅ | ✅ | ✅ | ❌ |
| Editar módulo | ✅ | ✅ | ✅ | ❌ |
| Cambiar estado | ✅ | ✅ | ✅ | ❌ |
| Eliminar módulo | ✅ | ✅ | ❌ | ❌ |
| Subir archivos | ✅ | ✅ | ✅ | ❌ |
| Eliminar archivos | ✅ | ✅ | ❌ | ❌ |
| Ingerir corridas de RunQA | ✅ | ✅ | ✅ | ❌ |
| Gestionar usuarios (`/api/users`) | ✅ | ❌ | ❌ | ❌ |

---

## Estructura del proyecto

```
qa-reports-backend/
├── src/main/java/com/royalnet/qareports/
│   ├── config/
│   │   ├── SecurityConfig.java       # Spring Security + JWT + CORS
│   │   ├── GoogleDriveConfig.java    # Bean de Google Drive
│   │   └── DataInitializer.java      # Usuario admin inicial
│   ├── controller/
│   │   ├── AuthController.java       # Login
│   │   ├── UserController.java       # Alta / listado / baja de usuarios (INFRA)
│   │   └── ModuleController.java     # CRUD módulos + archivos
│   ├── dto/
│   │   └── Dtos.java                 # Todos los DTOs
│   ├── entity/
│   │   ├── User.java
│   │   ├── QaModule.java
│   │   └── ModuleFile.java
│   ├── enums/
│   │   ├── ProjectType.java          # ERP, MEDICAL
│   │   ├── ModuleStatus.java         # 5 estados
│   │   └── UserRole.java
│   ├── exception/
│   │   ├── GlobalExceptionHandler.java
│   │   ├── ResourceNotFoundException.java
│   │   └── BadRequestException.java
│   ├── repository/
│   │   ├── UserRepository.java
│   │   ├── QaModuleRepository.java
│   │   └── ModuleFileRepository.java
│   ├── security/
│   │   ├── JwtUtils.java
│   │   └── JwtAuthFilter.java        # + QaUserDetailsService
│   └── service/
│       ├── QaModuleService.java      # Interface
│       ├── GoogleDriveService.java   # Subida/eliminación Drive
│       └── impl/
│           └── QaModuleServiceImpl.java
└── src/main/resources/
    ├── application.yml
    └── google-credentials.json       # ← tú lo colocas aquí
```
