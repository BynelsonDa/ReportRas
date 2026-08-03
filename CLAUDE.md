# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

```bash
# Build
mvn clean package

# Run the application (requires PostgreSQL and env vars)
mvn spring-boot:run

# Run all tests
mvn test

# Run a single test class
mvn test -Dtest=ClassName

# Run a single test method
mvn test -Dtest=ClassName#methodName
```

## Required environment variables

| Variable | Default | Purpose |
|---|---|---|
| `DB_USERNAME` | `postgres` | PostgreSQL user |
| `DB_PASSWORD` | `postgres` | PostgreSQL password |
| `JWT_SECRET` | long string in yml | JWT signing key |
| `GOOGLE_CREDENTIALS_PATH` | `classpath:google-credentials.json` | Service account JSON for Drive |
| `GOOGLE_DRIVE_ROOT_FOLDER_ID` | — | Drive folder ID where QA evidence is stored |
| `CORS_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Allowed frontend origins |

The app expects PostgreSQL at `localhost:5432/qa_reports_db`. Schema is managed by Hibernate (`ddl-auto: update`).

On first run, `DataInitializer` seeds an admin user with username `admin`, role
`INFRA`, and the password from the `ADMIN_PASSWORD` env var.

## Architecture

### Package layout

```
com.royalnet.qareports
├── config/          # SecurityConfig, GoogleDriveConfig, DataInitializer
├── controller/      # AuthController, ModuleController
├── dto/             # Dtos.java — all DTOs as static inner classes
├── entity/          # User, QaModule, ModuleFile
├── enums/           # UserRole, ProjectType, ModuleStatus
├── exception/       # GlobalExceptionHandler, BadRequestException, ResourceNotFoundException
├── repository/      # JPA repositories
├── security/        # JwtAuthFilter, JwtUtils
└── service/         # QaModuleService (interface) + impl/, GoogleDriveService
```

### Request flow

`Controller → QaModuleService (interface) → QaModuleServiceImpl → Repository + GoogleDriveService`

All HTTP responses are wrapped in `ApiResponse<T>` (fields: `success`, `message`, `data`). Exceptions thrown as `ResourceNotFoundException` (→ 404) or `BadRequestException` (→ 400) are handled centrally by `GlobalExceptionHandler`.

### Domain model

- **`QaModule`** — core entity. Tracks a QA testing module with `name`, `projectType` (`ERP` or `MEDICAL`), `status`, `coverage` (0–100), `assignee`, and a `driveFolderId` pointing to its folder in Google Drive.
- **`ModuleFile`** — evidence files (e.g. Playwright recordings) attached to a module. Stores `driveFileId` and `driveViewUrl`; the actual bytes live in Google Drive.
- **`User`** — authentication principal. Single `role` column; the hierarchy is
  resolved at authentication time, not in the database.

### Security model

JWT stateless auth. `JwtAuthFilter` validates the `Authorization: Bearer <token>`
header on every request and rejects tokens of deactivated accounts. Roles are
hierarchical — `QaUserDetailsService` expands a user's single `role` into all the
authorities it implies (`UserRole.impliedRoles()`), so a rule written for
`QA_LEAD` also admits `INFRA`:

- `INFRA` — infrastructure admin. Everything `QA_LEAD` can do, plus user
  management under `/api/users/**`.
- `QA_LEAD` — full QA access including DELETE.
- `QA_ANALYST` — can create/update modules, upload files, and ingest RunQA runs.
- `VIEWER` — read-only.

Note: `@WithMockUser(roles = {"INFRA"})` in tests does NOT go through
`QaUserDetailsService`, so it does not expand. Tests must list every role
explicitly.

### Google Drive integration

`GoogleDriveService` uses a service account (credentials JSON). When a module is created, a Drive folder is created inside the configured root folder. Files uploaded via `POST /api/modules/{id}/files` are stored in that folder with public reader permission and the `webViewLink` is persisted in `ModuleFile.driveViewUrl`. Drive errors during module creation are logged as warnings (non-fatal); errors during file upload are thrown as `RuntimeException`.

### Status transitions

`ModuleStatus`: `NOT_STARTED → IN_PROGRESS → DONE / IN_REPAIR → VERIFIED`

Setting status to `DONE` or `VERIFIED` via `PATCH /api/modules/{id}/status` automatically sets `coverage = 100`.
