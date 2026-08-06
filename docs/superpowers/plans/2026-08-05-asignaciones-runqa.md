# Asignaciones y notificaciones en RunQA Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Permitir que únicamente Infraestructura programe pruebas desde el panel web y que el QA consulte sus días asignados y notificaciones desde RunQA, con avisos nativos al asignar y el día de ejecución.

**Architecture:** `ReportRas_Backe` sigue siendo la fuente de verdad y aplica permisos y aislamiento por usuario. `Frontend_RasiReport` conserva el calendario administrativo sólo para `INFRA`. RunQA consume el mismo contrato mediante su proceso principal, mantiene el JWT fuera del renderer y presenta calendario, campana y avisos nativos con deduplicación local.

**Tech Stack:** Java 17, Spring Boot 3.2.5, Spring Security, Spring Data JPA, PostgreSQL/H2, React 18, Vite 5, Vitest 2, Electron 30, Node test runner y `electron-updater`.

## Global Constraints

- Los únicos roles válidos son `INFRA` y `QA`; `INFRA` hereda los permisos operativos de `QA`.
- Sólo `INFRA` puede crear, modificar, pausar o reactivar asignaciones y consultar el calendario global.
- `QA` sólo puede consultar programaciones, ocurrencias y notificaciones propias; el backend aplica el aislamiento.
- La campana interna registra asignación, cambio, retiro, cancelación, reactivación, vencimiento del día y atraso.
- Los avisos nativos se limitan a `EXECUTION_ASSIGNED` y `EXECUTION_DUE_TODAY`.
- RunQA no se ejecutará en segundo plano y no se agregará correo, mensajería ni ejecución directa desde una asignación.
- El JWT permanece cifrado en el proceso principal de Electron y nunca se expone por `preload.js`.
- Se elimina únicamente la verificación/descarga de Node.js y npm; se conservan login, `electron-updater` y actualización Git de repositorios.
- No agregar dependencias nuevas: las tres aplicaciones ya contienen lo necesario.
- En `Qa_test_ejec`, preservar y excluir de los commits los archivos ajenos ya presentes: `.claude/`, `docs/superpowers/plans/2026-07-27-distribucion-urgente.md`, `docs/superpowers/specs/2026-07-27-distribucion-urgente-design.md` y `electron-app/.wine-runqa/`.
- La migración de roles debe ejecutarse en producción antes de desplegar el enum de dos roles; Hibernate usa `ddl-auto: update`, pero no transforma valores existentes.

## Repositories and File Boundaries

| Repositorio | Archivos/unidades | Responsabilidad |
| --- | --- | --- |
| `ReportRas_Backe` | `UserRole`, `SecurityConfig`, controladores y pruebas de seguridad | Modelo de dos roles y matriz de permisos. |
| `ReportRas_Backe` | `ExecutionScheduleService*`, repositorios y `ExecutionController` | Filtrar calendarios por usuario y exponer observaciones. |
| `ReportRas_Backe` | `Notification*`, `NotificationService*` y servicio de programaciones | Persistir destinos y emitir el ciclo de notificaciones. |
| `Frontend_RasiReport` | `auth/access.js`, login, usuarios y pruebas | Contrato `INFRA`/`QA` y rechazo de sesiones antiguas. |
| `Frontend_RasiReport` | calendario y `executionNavigation.js` | Control exclusivo de Infra y navegación por `targetDate`. |
| `Qa_test_ejec/electron-app` | arranque, preload, IPC y README | Inicio directo y puente seguro al backend. |
| `Qa_test_ejec/electron-app` | `main/server/native-notifications.js` | Filtrar y deduplicar avisos nativos. |
| `Qa_test_ejec/electron-app` | `renderer/assignments.js` | Cálculos puros del calendario, probables con Node. |
| `Qa_test_ejec/electron-app` | `renderer/notifications.js` | Cálculos puros de campana y navegación. |
| `Qa_test_ejec/electron-app` | `renderer.js`, `index.html`, `styles.css` | Vista Asignaciones, campana, sondeo y estados de error. |

---

### Task 1: Reducir el backend a los roles `INFRA` y `QA`

**Repository:** `ReportRas_Backe`

**Files:**
- Create: `migrations/2026-08-05-dos-roles.sql`
- Modify: `src/main/java/com/royalnet/qareports/enums/UserRole.java`
- Modify: `src/main/java/com/royalnet/qareports/config/SecurityConfig.java`
- Modify: `src/main/java/com/royalnet/qareports/controller/UserController.java`
- Modify: `src/main/java/com/royalnet/qareports/controller/RunController.java`
- Modify: `src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java`
- Modify: `src/test/java/com/royalnet/qareports/controller/ModuleOptionsTest.java`
- Modify: `src/test/java/com/royalnet/qareports/controller/RunControllerTest.java`
- Modify: `src/test/java/com/royalnet/qareports/controller/RunStatsControllerTest.java`
- Modify: `src/test/java/com/royalnet/qareports/controller/UserControllerTest.java`
- Modify: `src/test/java/com/royalnet/qareports/entity/UserBuilderTest.java`
- Modify: `src/test/java/com/royalnet/qareports/security/JwtAuthFilterTest.java`
- Modify: `src/test/java/com/royalnet/qareports/service/ExecutionBusinessTimeTest.java`
- Modify: `src/test/java/com/royalnet/qareports/service/ExecutionMatchingServiceTest.java`
- Modify: `src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java`
- Modify: `src/test/java/com/royalnet/qareports/service/ExecutionSweepJobTest.java`
- Modify: `src/test/java/com/royalnet/qareports/service/NotificationServiceTest.java`
- Modify: `src/test/java/com/royalnet/qareports/service/OccurrenceMaterializerTest.java`
- Test: `src/test/java/com/royalnet/qareports/enums/UserRoleTest.java`
- Test: `src/test/java/com/royalnet/qareports/security/SecurityRulesTest.java`
- Test: `src/test/java/com/royalnet/qareports/security/QaUserDetailsServiceTest.java`
- Test: `src/test/java/com/royalnet/qareports/security/ExecutionSecurityTest.java`
- Test: `src/test/java/com/royalnet/qareports/controller/UserControllerTest.java`

**Interfaces:**
- Produces: `UserRole.INFRA`, `UserRole.QA`; authorities `ROLE_INFRA`, `ROLE_QA`.
- Produces: default role for `POST /api/users` is `QA`.
- Produces: operational writes accept `ROLE_QA`; administrative reads/deletes and assignment mutations require `ROLE_INFRA`.

- [ ] **Step 1: Replace the hierarchy tests with the two-role contract**

```java
@Test
void infraHeredaQa() {
    assertThat(UserRole.INFRA.impliedRoles())
            .containsExactlyInAnyOrder(UserRole.INFRA, UserRole.QA);
}

@Test
void qaSoloSeRepresentaASiMismo() {
    assertThat(UserRole.QA.impliedRoles()).containsExactly(UserRole.QA);
}
```

Update `QaUserDetailsServiceTest` to expect `ROLE_INFRA` + `ROLE_QA` for Infra and only `ROLE_QA` for QA. Update `ExecutionSecurityTest` so `@WithMockUser(username="qa", roles="QA")` gets 200 on GET occurrences and 403 on POST, while `roles={"INFRA","QA"}` crosses authorization and receives 400 for an intentionally invalid POST body.

- [ ] **Step 2: Run the focused tests and confirm the removed constants fail compilation**

Run:

```bash
mvn -Dtest=UserRoleTest,QaUserDetailsServiceTest,SecurityRulesTest,ExecutionSecurityTest test
```

Expected: FAIL because `UserRole.QA` does not exist and the old authorization rules do not match.

- [ ] **Step 3: Implement the two-value enum and exact permission mapping**

```java
public enum UserRole {
    INFRA,
    QA;

    public Set<UserRole> impliedRoles() {
        return Collections.unmodifiableSet(EnumSet.range(this, QA));
    }
}
```

Apply this mapping in `SecurityConfig` and `RunController`:

```java
.requestMatchers(HttpMethod.POST, "/api/runs").hasRole("QA")
.requestMatchers(HttpMethod.POST, "/api/sync/**").hasRole("QA")
.requestMatchers(HttpMethod.POST, "/api/modules/**").hasRole("QA")
.requestMatchers(HttpMethod.PUT, "/api/modules/**").hasRole("QA")
.requestMatchers(HttpMethod.PATCH, "/api/modules/**").hasRole("QA")
.requestMatchers(HttpMethod.DELETE, "/api/modules/**").hasRole("INFRA")
.requestMatchers(HttpMethod.POST, "/api/modules/*/files").hasRole("QA")
.requestMatchers(HttpMethod.DELETE, "/api/modules/*/files/**").hasRole("INFRA")
.requestMatchers(HttpMethod.GET, "/api/executions/projects").hasRole("INFRA")
.requestMatchers(HttpMethod.GET, "/api/executions/assignable-users").hasRole("INFRA")
.requestMatchers(HttpMethod.POST, "/api/executions").hasRole("INFRA")
.requestMatchers(HttpMethod.PUT, "/api/executions/**").hasRole("INFRA")
.requestMatchers(HttpMethod.PATCH, "/api/executions/**").hasRole("INFRA")
```

Change `RunController` to `@PreAuthorize("hasRole('INFRA')")` and `UserController` to default missing roles with `UserRole.QA`.
Change `listAssignableUsers()` to query only `List.of(UserRole.QA)`. Keep the
generic authenticated GET rule for `/api/executions` and
`/api/executions/occurrences` after the two exact Infra-only GET matchers.

- [ ] **Step 4: Update all backend fixtures without widening permissions**

Use these deterministic replacements in tests and comments:

- `QA_ANALYST` fixtures that execute/sync become `QA`.
- `QA_LEAD` fixtures that administer reports, modules or schedules become `INFRA`.
- `VIEWER` read-only fixtures become `QA`, while assertions for forbidden administrative actions remain forbidden.
- User creation JSON expects `"role":"QA"`.

Run:

```bash
rg -n 'QA_LEAD|QA_ANALYST|VIEWER' src/main src/test
```

Expected: no matches.

- [ ] **Step 5: Add the production role migration record**

```sql
-- Ejecutar en producción antes de desplegar el enum UserRole de dos valores.
UPDATE users
SET role = 'QA'
WHERE role IN ('QA_LEAD', 'QA_ANALYST', 'VIEWER');

-- Verificación esperada: únicamente INFRA y QA.
SELECT role, COUNT(*) FROM users GROUP BY role ORDER BY role;
```

- [ ] **Step 6: Run the full backend suite**

Run: `mvn test`

Expected: BUILD SUCCESS and no test references a removed role.

- [ ] **Step 7: Commit**

```bash
git add migrations/2026-08-05-dos-roles.sql src/main src/test
git commit -m "feat: reduce access model to infra and qa"
```

---

### Task 2: Enforce per-QA isolation for schedules and occurrences

**Repository:** `ReportRas_Backe`

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/controller/ExecutionController.java`
- Modify: `src/main/java/com/royalnet/qareports/service/ExecutionScheduleService.java`
- Modify: `src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java`
- Modify: `src/main/java/com/royalnet/qareports/repository/ExecutionScheduleRepository.java`
- Modify: `src/main/java/com/royalnet/qareports/repository/ExecutionOccurrenceRepository.java`
- Modify: `src/main/java/com/royalnet/qareports/dto/Dtos.java`
- Test: `src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java`
- Test: `src/test/java/com/royalnet/qareports/security/ExecutionSecurityTest.java`

**Interfaces:**
- Produces: `listSchedules(Long projectId, Long assignedToId, String requester, boolean canSeeAll)`.
- Produces: `listOccurrences(LocalDate from, LocalDate to, String requester, boolean canSeeAll)`.
- Produces: `OccurrenceView.notes: String`.
- Consumes: authorities `ROLE_INFRA` and `ROLE_QA` from Task 1.

- [ ] **Step 1: Write service tests proving a QA cannot see another QA's rows**

Create two users and two occurrences on the same date, then assert:

```java
List<OccurrenceView> propias = service.listOccurrences(
        fecha, fecha, qaUno.getUsername(), false);
assertThat(propias).extracting(OccurrenceView::getAssignedToId)
        .containsExactly(qaUno.getId());

List<OccurrenceView> globales = service.listOccurrences(
        fecha, fecha, infra.getUsername(), true);
assertThat(globales).extracting(OccurrenceView::getAssignedToId)
        .containsExactlyInAnyOrder(qaUno.getId(), qaDos.getId());
```

Add an equivalent schedule assertion and verify `OccurrenceView.getNotes()` returns the schedule observations.

- [ ] **Step 2: Run the focused test and confirm the new signatures are absent**

Run: `mvn -Dtest=ExecutionScheduleServiceTest test`

Expected: FAIL at compilation because the scoped overloads and `notes` do not exist.

- [ ] **Step 3: Add repository queries scoped by assignee**

```java
// ExecutionScheduleRepository
List<ExecutionSchedule> findByAssignedTo(User assignedTo);

// ExecutionOccurrenceRepository
List<ExecutionOccurrence> findByDueDateBetweenAndAssignedToOrderByDueDateAsc(
        LocalDate from, LocalDate to, User assignedTo);
```

In the service, resolve `requester` to a `User` only when `canSeeAll` is false. Apply optional `projectId` after choosing the global or personal schedule collection. Never honor a QA-provided `assignedToId` as a way to select somebody else.

- [ ] **Step 4: Pass authenticated scope from the controller**

```java
private boolean canSeeAll(Authentication auth) {
    return auth.getAuthorities().stream()
            .anyMatch(a -> a.getAuthority().equals("ROLE_INFRA"));
}
```

Add `Authentication auth` to both GET handlers and call the scoped service signatures with `auth.getName()` and `canSeeAll(auth)`. Map `schedule.getNotes()` into `OccurrenceView.notes`.

- [ ] **Step 5: Add an HTTP isolation assertion**

Seed an occurrence for `qa-dos`, call the date range as `@WithMockUser(username="qa-uno", roles="QA")`, and assert JSON does not contain the second user's `assignedToId`. Keep the existing anonymous 401 and QA mutation 403 assertions.

- [ ] **Step 6: Run focused and full tests**

Run:

```bash
mvn -Dtest=ExecutionScheduleServiceTest,ExecutionSecurityTest test
mvn test
```

Expected: both commands finish with BUILD SUCCESS.

- [ ] **Step 7: Commit**

```bash
git add src/main/java/com/royalnet/qareports/controller/ExecutionController.java src/main/java/com/royalnet/qareports/service src/main/java/com/royalnet/qareports/repository src/main/java/com/royalnet/qareports/dto/Dtos.java src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java src/test/java/com/royalnet/qareports/security/ExecutionSecurityTest.java
git commit -m "feat: isolate execution calendar by qa"
```

---

### Task 3: Extend persisted notifications with navigation targets

**Repository:** `ReportRas_Backe`

**Files:**
- Create: `migrations/2026-08-05-destinos-notificaciones.sql`
- Modify: `src/main/java/com/royalnet/qareports/enums/NotificationType.java`
- Modify: `src/main/java/com/royalnet/qareports/entity/Notification.java`
- Modify: `src/main/java/com/royalnet/qareports/dto/Dtos.java`
- Modify: `src/main/java/com/royalnet/qareports/service/NotificationService.java`
- Modify: `src/main/java/com/royalnet/qareports/service/impl/NotificationServiceImpl.java`
- Test: `src/test/java/com/royalnet/qareports/entity/ExecutionEntitiesBuilderTest.java`
- Test: `src/test/java/com/royalnet/qareports/service/NotificationServiceTest.java`

**Interfaces:**
- Produces notification types: `EXECUTION_ASSIGNED`, `EXECUTION_UPDATED`, `EXECUTION_REMOVED`, `EXECUTION_CANCELLED`, `EXECUTION_REACTIVATED`, `EXECUTION_DUE_TODAY`, `EXECUTION_OVERDUE`.
- Produces: `NotificationView.scheduleId: Long`, `NotificationView.targetDate: LocalDate`.
- Preserves: `NotificationView.dueDate` during the coordinated rollout, mapped from the occurrence when present.
- Produces named service methods `notifyAssigned`, `notifyUpdated`, `notifyRemoved`, `notifyCancelled`, `notifyReactivated`, plus existing daily methods.

- [ ] **Step 1: Write failing mapping tests for schedule and target date**

```java
notificationService.notifyAssigned(schedule, targetDate);

NotificationView view = notificationService.listMine(qa.getUsername(), false).get(0);
assertThat(view.getType()).isEqualTo(NotificationType.EXECUTION_ASSIGNED);
assertThat(view.getScheduleId()).isEqualTo(schedule.getId());
assertThat(view.getTargetDate()).isEqualTo(targetDate);
assertThat(view.isRead()).isFalse();
```

Also extend the due-today test to assert the schedule id and the occurrence due date are returned as `targetDate`.

- [ ] **Step 2: Run the tests and verify the new API is missing**

Run: `mvn -Dtest=NotificationServiceTest,ExecutionEntitiesBuilderTest test`

Expected: FAIL at compilation for the new type, fields and method.

- [ ] **Step 3: Add entity, DTO and service contracts**

```java
@ManyToOne(fetch = FetchType.LAZY)
@JoinColumn(name = "schedule_id")
private ExecutionSchedule schedule;

@Column(name = "target_date")
private LocalDate targetDate;
```

Define the named service methods exactly as:

```java
void notifyAssigned(ExecutionSchedule schedule, LocalDate targetDate);
void notifyUpdated(ExecutionSchedule schedule, LocalDate targetDate);
void notifyRemoved(ExecutionSchedule schedule, User previousAssignee, LocalDate targetDate);
void notifyCancelled(ExecutionSchedule schedule, LocalDate targetDate);
void notifyReactivated(ExecutionSchedule schedule, LocalDate targetDate);
```

Keep `notifyDueToday(ExecutionOccurrence)` and `notifyOverdue(ExecutionOccurrence)`. All paths call one private `create(recipient, type, title, message, schedule, occurrence, targetDate)` method. `toView` maps `scheduleId` and `targetDate` directly and keeps mapping legacy `dueDate` from the occurrence.

- [ ] **Step 4: Record the production schema/backfill SQL**

```sql
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS schedule_id BIGINT REFERENCES execution_schedules(id);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS target_date DATE;

UPDATE notifications n
SET schedule_id = o.schedule_id,
    target_date = o.due_date
FROM execution_occurrences o
WHERE n.occurrence_id = o.id
  AND (n.schedule_id IS NULL OR n.target_date IS NULL);
```

Document that Hibernate creates missing columns on startup, while this SQL preserves navigation for existing notifications and is applied during deployment.

- [ ] **Step 5: Run focused and full tests**

Run:

```bash
mvn -Dtest=NotificationServiceTest,ExecutionEntitiesBuilderTest,ExecutionSweepJobTest test
mvn test
```

Expected: BUILD SUCCESS; due and overdue behavior remains green.

- [ ] **Step 6: Commit**

```bash
git add migrations/2026-08-05-destinos-notificaciones.sql src/main/java/com/royalnet/qareports/enums/NotificationType.java src/main/java/com/royalnet/qareports/entity/Notification.java src/main/java/com/royalnet/qareports/dto/Dtos.java src/main/java/com/royalnet/qareports/service/NotificationService.java src/main/java/com/royalnet/qareports/service/impl/NotificationServiceImpl.java src/test/java/com/royalnet/qareports/entity/ExecutionEntitiesBuilderTest.java src/test/java/com/royalnet/qareports/service/NotificationServiceTest.java
git commit -m "feat: add assignment notification targets"
```

---

### Task 4: Emit notifications for the complete assignment lifecycle

**Repository:** `ReportRas_Backe`

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java`
- Modify: `src/main/java/com/royalnet/qareports/repository/ExecutionOccurrenceRepository.java`
- Test: `src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java`

**Interfaces:**
- Consumes: named notification methods from Task 3.
- Produces: one persistent lifecycle notification per meaningful schedule mutation.
- Produces: `findFirstByScheduleAndDueDateGreaterThanEqualAndStatusOrderByDueDateAsc(schedule, date, SCHEDULED)` for target selection without reopening obsolete cancelled dates.

- [ ] **Step 1: Write failing lifecycle tests**

Add separate tests covering these exact expectations:

```java
assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(qa))
        .extracting(Notification::getType)
        .containsExactly(NotificationType.EXECUTION_ASSIGNED);
```

- Updating title/notes with the same assignee adds one `EXECUTION_UPDATED`.
- Submitting an identical request adds no notification.
- Reassigning adds `EXECUTION_REMOVED` to the previous QA with the old first pending date and `EXECUTION_ASSIGNED` to the new QA with the new first pending date.
- `setActive(id, false)` adds `EXECUTION_CANCELLED` once; repeating false adds nothing.
- `setActive(id, true)` adds `EXECUTION_REACTIVATED` once; repeating true adds nothing.
- Every notification has the first affected future date as `targetDate`.

- [ ] **Step 2: Run the lifecycle tests and confirm they fail**

Run: `mvn -Dtest=ExecutionScheduleServiceTest test`

Expected: FAIL because schedule mutations do not emit notifications.

- [ ] **Step 3: Add deterministic target-date lookup**

```java
Optional<ExecutionOccurrence> findFirstByScheduleAndDueDateGreaterThanEqualAndStatusOrderByDueDateAsc(
        ExecutionSchedule schedule, LocalDate date, OccurrenceStatus status);
```

Use `LocalDate.now(businessClock)` and fall back to `schedule.getStartDate()` only when the materialized set has no future row.

- [ ] **Step 4: Detect meaningful changes before mutating the entity**

Create a private immutable snapshot in `ExecutionScheduleServiceImpl` containing project id, module id, assignee id, title, notes, recurrence, weekdays, day of month, interval, start date, end date and active. Compare snapshots with value equality. Do not use `updatedAt` or entity identity.

Resolve `previousTargetDate` before changing the schedule and `newTargetDate`
after regeneration. After save/materialization:

```java
if (!before.equals(after)) {
    if (!before.assignedToId().equals(after.assignedToId())) {
        notificationService.notifyRemoved(schedule, previousAssignee, previousTargetDate);
        notificationService.notifyAssigned(schedule, newTargetDate);
    } else {
        notificationService.notifyUpdated(schedule, newTargetDate);
    }
}
```

For active changes, return immediately when the requested state equals the current state. Otherwise materialize/cancel first, resolve the affected date, then call `notifyCancelled` or `notifyReactivated` inside the existing transaction.

- [ ] **Step 5: Verify transaction and deduplication behavior**

Run:

```bash
mvn -Dtest=ExecutionScheduleServiceTest,ExecutionSweepJobTest,NotificationServiceTest test
mvn test
```

Expected: BUILD SUCCESS; the daily job still produces only one due/overdue notification per occurrence.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java src/main/java/com/royalnet/qareports/repository/ExecutionOccurrenceRepository.java src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java
git commit -m "feat: notify qa about assignment changes"
```

---

### Task 5: Update the panel web to the two-role contract

**Repository:** `Frontend_RasiReport`

**Files:**
- Modify: `src/auth/access.js`
- Modify: `src/auth/access.test.js`
- Modify: `src/screens/LoginScreen.jsx`
- Modify: `src/context/AppContext.jsx`
- Modify: `src/screens/UsersTab.jsx`
- Modify: `src/screens/ExecutionTab.jsx`

**Interfaces:**
- Consumes: backend roles `INFRA`, `QA` from Task 1.
- Produces: `esRolVigente(role)`, `puedeEntrarAlPanel(role)`, `puedeProgramarEjecuciones(role)`.
- Rule: the administrative web panel accepts `INFRA`; QA uses RunQA.

- [ ] **Step 1: Replace access tests with the approved role matrix**

```js
it('reconoce únicamente los dos roles vigentes', () => {
  expect(esRolVigente('INFRA')).toBe(true);
  expect(esRolVigente('QA')).toBe(true);
  expect(esRolVigente('ROL_ANTERIOR')).toBe(false);
});

it('sólo infraestructura entra y programa en el panel administrativo', () => {
  expect(puedeEntrarAlPanel('INFRA')).toBe(true);
  expect(puedeEntrarAlPanel('QA')).toBe(false);
  expect(puedeProgramarEjecuciones('INFRA')).toBe(true);
  expect(puedeProgramarEjecuciones('QA')).toBe(false);
});
```

Assert `etiquetaDeRol('QA') === 'QA'` and removed roles return an empty label.

- [ ] **Step 2: Run the access tests and verify failure**

Run: `npm test -- src/auth/access.test.js`

Expected: FAIL because `esRolVigente` and the new role matrix are absent.

- [ ] **Step 3: Implement the role helpers and clear stale sessions**

```js
const ROLES_VIGENTES = ['INFRA', 'QA'];
export const esRolVigente = rol => ROLES_VIGENTES.includes(rol);
export const puedeEntrarAlPanel = rol => rol === 'INFRA';
export const puedeGestionarUsuarios = rol => rol === 'INFRA';
export const puedeProgramarEjecuciones = rol => rol === 'INFRA';
```

In `AppContext`, validate the stored session before choosing `stage: 'app'`; call `clearSession()` and start at `login` when its role is removed or not allowed in this panel. Keep login API public so the same `QA` credentials remain valid in Electron.

- [ ] **Step 4: Restrict the user form to current roles**

```js
const ROLES = ['INFRA', 'QA'];
const FORM_VACIO = { username: '', email: '', password: '', fullName: '', role: 'QA' };
```

Replace the old explanatory copy with: `QA usa RunQA; Infraestructura administra el panel y las asignaciones.` Update login comments so they no longer mention four roles.

- [ ] **Step 5: Confirm no runtime source references removed roles**

Run:

```bash
rg -n 'QA_LEAD|QA_ANALYST|VIEWER' src
npm test
npm run build
```

Expected: `rg` prints no matches; tests pass; Vite build succeeds.

- [ ] **Step 6: Commit**

```bash
git add src/auth src/screens/LoginScreen.jsx src/context/AppContext.jsx src/screens/UsersTab.jsx src/screens/ExecutionTab.jsx
git commit -m "feat: restrict web panel to infrastructure"
```

---

### Task 6: Navigate web notifications with the generalized target date

**Repository:** `Frontend_RasiReport`

**Files:**
- Modify: `src/screens/execution/executionNavigation.js`
- Modify: `src/screens/execution/executionNavigation.test.js`
- Modify: `src/components/NotificationBell.jsx`

**Interfaces:**
- Consumes: `NotificationView.targetDate` from Task 3.
- Produces: `notificationClickPlan(notification)` with `{ shouldMarkRead, tab: 'execution', targetDate }`.

- [ ] **Step 1: Write target-date-first navigation tests**

```js
expect(notificationClickPlan({ read: false, targetDate: '2026-09-17' })).toEqual({
  shouldMarkRead: true,
  tab: 'execution',
  targetDate: '2026-09-17',
});
```

Add a compatibility assertion that old `{ dueDate: '2026-09-18' }` still produces that date during the coordinated rollout, and null is preserved when neither field exists.

- [ ] **Step 2: Run the navigation test and confirm it fails**

Run: `npm test -- src/screens/execution/executionNavigation.test.js`

Expected: FAIL because the function still returns `dueDate`.

- [ ] **Step 3: Implement target-date navigation**

```js
export function notificationClickPlan(notification) {
  return {
    shouldMarkRead: !notification.read,
    tab: 'execution',
    targetDate: notification.targetDate ?? notification.dueDate ?? null,
  };
}
```

In `NotificationBell`, pass `plan.targetDate` to `navigateToExecutionDate`. Do not optimistically mark read before the PATCH succeeds.

- [ ] **Step 4: Run full frontend verification**

Run:

```bash
npm test
npm run build
```

Expected: all Vitest tests pass and Vite emits `dist/` successfully.

- [ ] **Step 5: Commit**

```bash
git add src/screens/execution/executionNavigation.js src/screens/execution/executionNavigation.test.js src/components/NotificationBell.jsx
git commit -m "feat: open assignment notifications by target date"
```

---

### Task 7: Remove the Node/npm startup gateway from RunQA

**Repository:** `Qa_test_ejec` (work inside `electron-app/` for commands)

**Files:**
- Create: `electron-app/test/startup-contract.test.js`
- Delete: `electron-app/test/runtime-check.test.js`
- Delete: `electron-app/main/runtime/check.js`
- Modify: `electron-app/renderer/renderer.js`
- Modify: `electron-app/preload.js`
- Modify: `electron-app/main/ipc.js`
- Modify: `electron-app/renderer/styles.css`
- Modify: `electron-app/README.md`

**Interfaces:**
- Produces startup sequence: version/update wiring → auth status → authenticated app.
- Preserves: `main/runtime/node-process.js`, login, app updater and repository updater.

- [ ] **Step 1: Add a failing static startup contract test**

```js
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const root = path.join(__dirname, '..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');

test('el arranque no verifica ni ofrece descargar Node o npm', () => {
  assert.doesNotMatch(read('renderer/renderer.js'), /ensureRuntime|renderRuntimeChecking|renderRuntimeSetup/);
  assert.doesNotMatch(read('preload.js'), /checkRuntime|openNodeDownload/);
  assert.doesNotMatch(read('main/ipc.js'), /runtime:check|runtime:openNodeDownload/);
});
```

- [ ] **Step 2: Run the contract and verify it fails**

Run: `node --test test/startup-contract.test.js`

Expected: FAIL with matches for the current runtime gate.

- [ ] **Step 3: Remove only the startup gateway**

Delete `if (!await ensureRuntime()) return;` from `init()`, the three renderer functions, the two preload methods, both IPC handlers and the unused `checkRuntime` import. Remove `.runtime-*` CSS and the obsolete README section. Delete `main/runtime/check.js` and its unit test; keep `main/runtime/node-process.js` because Playwright execution still uses it.

- [ ] **Step 4: Run RunQA tests**

Run: `npm test`

Expected: every Node test, including `startup-contract.test.js`, passes.

- [ ] **Step 5: Commit without unrelated files**

```bash
git add electron-app/main/ipc.js electron-app/preload.js electron-app/renderer/renderer.js electron-app/renderer/styles.css electron-app/README.md electron-app/test/startup-contract.test.js
git add -u electron-app/main/runtime/check.js electron-app/test/runtime-check.test.js
git commit -m "fix: start RunQA without runtime gateway"
```

---

### Task 8: Add authenticated assignment and notification APIs to RunQA

**Repository:** `Qa_test_ejec`

**Files:**
- Modify: `electron-app/main/server/client.js`
- Modify: `electron-app/main/server/session.js`
- Modify: `electron-app/main/ipc.js`
- Modify: `electron-app/preload.js`
- Test: `electron-app/test/server-client.test.js`
- Test: `electron-app/test/server-session.test.js`

**Interfaces:**
- Produces client methods `listOccurrences(token, { from, to })`, `listNotifications(token, { unreadOnly })`, `markNotificationRead(token, id)`, `markAllNotificationsRead(token)`.
- Produces renderer bridge methods with the same purposes under `window.qa`.
- Produces IPC channels `assignments:list`, `notifications:list`, `notifications:read`, `notifications:readAll`.

- [ ] **Step 1: Write failing client contract tests**

```js
test('listOccurrences codifica el rango y devuelve data', async () => {
  const url = `${BASE}/api/executions/occurrences?from=2026-08-01&to=2026-08-31`;
  const routes = { [url]: { status: 200, body: { success: true, data: [{ id: 7 }] } } };
  const res = await createServerClient({ baseUrl: BASE, fetchImpl: fakeFetch(routes) })
    .listOccurrences('tok', { from: '2026-08-01', to: '2026-08-31' });
  assert.deepEqual(res, { ok: true, data: [{ id: 7 }] });
});
```

Add tests for unread query encoding, PATCH one, PATCH all, network error and 401 mapped to `{ ok:false, code:'UNAUTHORIZED' }`.

- [ ] **Step 2: Add a failing stale-role session test**

```js
test('un rol eliminado no se considera una sesión vigente', () => {
  const session = createServerSession({ store: fakeStore(), safeStorage: fakeSafeStorage() });
  session.save(jwtWithExp(9999999999), { username: 'ana', role: 'ROL_ANTERIOR' });
  assert.equal(session.load(), null);
});
```

Run: `node --test test/server-client.test.js test/server-session.test.js`

Expected: FAIL for missing client methods and stale-role rejection.

- [ ] **Step 3: Implement response normalization without exposing the token**

Add a private helper in `client.js` that converts GET/PATCH results to `{ ok, data }` or the existing `NETWORK`/`UNAUTHORIZED`/`SERVER` shape. Validate `from` and `to` before building `URLSearchParams`. Keep the token only as an argument inside the main process.

In `server/session.js`, accept only saved users whose role is `INFRA` or `QA`; clear/ignore all other saved roles so the next screen is login.
Update the existing successful login/session fixtures from `QA_ANALYST` to `QA`;
keep `ROL_ANTERIOR` only in the rejection test.

- [ ] **Step 4: Register narrow IPC handlers and preload methods**

```js
ipcMain.handle('assignments:list', (_event, range) => withSession(
  token => newServerClient().listOccurrences(token, range)));
ipcMain.handle('notifications:list', (_event, options) => withSession(
  token => newServerClient().listNotifications(token, options)));
ipcMain.handle('notifications:read', (_event, id) => withSession(
  token => newServerClient().markNotificationRead(token, id)));
ipcMain.handle('notifications:readAll', () => withSession(
  token => newServerClient().markAllNotificationsRead(token)));
```

`withSession` returns `{ ok:false, code:'AUTH_REQUIRED' }` when missing/expired and clears the session on `UNAUTHORIZED`. Expose only:

```js
listAssignments: range => ipcRenderer.invoke('assignments:list', range),
listNotifications: options => ipcRenderer.invoke('notifications:list', options),
markNotificationRead: id => ipcRenderer.invoke('notifications:read', id),
markAllNotificationsRead: () => ipcRenderer.invoke('notifications:readAll'),
```

- [ ] **Step 5: Run focused and full tests**

Run:

```bash
node --test test/server-client.test.js test/server-session.test.js
npm test
```

Expected: all tests pass; no preload method returns a JWT.

- [ ] **Step 6: Commit**

```bash
git add electron-app/main/server/client.js electron-app/main/server/session.js electron-app/main/ipc.js electron-app/preload.js electron-app/test/server-client.test.js electron-app/test/server-session.test.js
git commit -m "feat: connect RunQA to assignment APIs"
```

---

### Task 9: Deduplicate the two permitted native notification types

**Repository:** `Qa_test_ejec`

**Files:**
- Create: `electron-app/main/server/native-notifications.js`
- Create: `electron-app/test/native-notifications.test.js`
- Modify: `electron-app/main/ipc.js`
- Modify: `electron-app/preload.js`

**Interfaces:**
- Produces: `createNativeNotificationService({ store, show })` with `process(notifications)`.
- `show({ id, title, body, targetDate })` is injected; tests do not import Electron.
- Produces renderer event `assignments:openDate` exposed as `onOpenAssignmentDate(callback)`.

- [ ] **Step 1: Write failing native notification tests**

```js
test('muestra únicamente asignación y vencimiento del día una sola vez', () => {
  const shown = [];
  const service = createNativeNotificationService({ store: fakeStore(), show: n => shown.push(n) });
  service.process([
    { id: 1, type: 'EXECUTION_ASSIGNED', title: 'Asignada', message: 'M', targetDate: '2026-08-10', read: false },
    { id: 2, type: 'EXECUTION_UPDATED', title: 'Cambio', message: 'M', targetDate: '2026-08-11', read: false },
    { id: 3, type: 'EXECUTION_DUE_TODAY', title: 'Hoy', message: 'M', targetDate: '2026-08-12', read: false },
  ]);
  service.process([{ id: 1, type: 'EXECUTION_ASSIGNED', read: false }]);
  assert.deepEqual(shown.map(n => n.id), [1, 3]);
});
```

Add a second test creating a new service with the same store to prove deduplication survives restart. Add a read-notification assertion: read items never trigger a native popup.

- [ ] **Step 2: Run the test and confirm the module is missing**

Run: `node --test test/native-notifications.test.js`

Expected: FAIL with `MODULE_NOT_FOUND`.

- [ ] **Step 3: Implement bounded persistent deduplication**

Use key `nativeNotificationIds`, accept only integer/string ids not already stored, and retain the latest 500 ids. Only these types are eligible:

```js
const NATIVE_TYPES = new Set(['EXECUTION_ASSIGNED', 'EXECUTION_DUE_TODAY']);
```

Pass `id` and `targetDate` through to `show`. Mark the id as shown after `show` returns successfully; if `show` throws, leave it pending and do not break processing of later items.

- [ ] **Step 4: Wire Electron's native Notification and click navigation**

In `ipc.js`, instantiate the service with the existing config store. The injected `show` must:

```js
if (!Notification.isSupported()) return;
const native = new Notification({ title, body });
native.on('click', () => {
  const win = getWindow();
  win?.show();
  win?.focus();
  win?.webContents.send('assignments:openDate', targetDate);
});
native.show();
```

Call `nativeNotifications.process(res.data)` only after a successful `notifications:list`. Expose `onOpenAssignmentDate` from preload; do not expose `Notification` itself.

- [ ] **Step 5: Run focused and full tests**

Run:

```bash
node --test test/native-notifications.test.js
npm test
```

Expected: all tests pass and only the two approved types are eligible.

- [ ] **Step 6: Commit**

```bash
git add electron-app/main/server/native-notifications.js electron-app/test/native-notifications.test.js electron-app/main/ipc.js electron-app/preload.js
git commit -m "feat: add deduplicated native assignment alerts"
```

---

### Task 10: Build a testable calendar model for RunQA

**Repository:** `Qa_test_ejec`

**Files:**
- Create: `electron-app/renderer/assignments.js`
- Create: `electron-app/test/assignments-model.test.js`
- Modify: `electron-app/renderer/index.html`

**Interfaces:**
- Produces global/CommonJS module `RunQaAssignments`.
- Produces: `monthGrid(year, month)`, `addMonths(year, month, delta)`, `monthLabel(year, month)`, `groupByDate(occurrences)`, `statusMeta(status)`, `selectionForDate(iso)`.

- [ ] **Step 1: Write failing pure calendar tests**

```js
const model = require('../renderer/assignments');

test('agosto de 2026 cubre semanas completas sin alterar fechas ISO', () => {
  const weeks = model.monthGrid(2026, 7);
  assert.equal(weeks[0][0].iso, '2026-07-26');
  assert.equal(weeks.at(-1).at(-1).iso, '2026-09-05');
});

test('agrupa ocurrencias y traduce estados', () => {
  const grouped = model.groupByDate([{ id: 1, dueDate: '2026-08-05', status: 'OVERDUE' }]);
  assert.equal(grouped['2026-08-05'][0].id, 1);
  assert.equal(model.statusMeta('OVERDUE').label, 'Atrasada');
});
```

Also test invalid ISO dates return null and these exact labels are stable: `SCHEDULED → Programada`, `ON_TIME → Completada a tiempo`, `LATE → Completada tarde`, `OVERDUE → Atrasada`, `CANCELLED → Cancelada`.

- [ ] **Step 2: Run the test and verify the module is missing**

Run: `node --test test/assignments-model.test.js`

Expected: FAIL with `MODULE_NOT_FOUND`.

- [ ] **Step 3: Implement a dependency-free UMD-style model**

```js
(function expose(root, factory) {
  const api = factory();
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  if (root) root.RunQaAssignments = api;
})(typeof window !== 'undefined' ? window : globalThis, function createModel() {
  // pure implementations; never read document, window.qa or localStorage
  return { monthGrid, addMonths, monthLabel, groupByDate, statusMeta, selectionForDate };
});
```

Use local calendar construction for grids and explicit `YYYY-MM-DD` parsing for notification targets to avoid UTC/Bogotá date shifts.

- [ ] **Step 4: Load the model before the renderer**

```html
<script src="assignments.js"></script>
<script src="renderer.js"></script>
```

- [ ] **Step 5: Run focused and full tests**

Run:

```bash
node --test test/assignments-model.test.js
npm test
```

Expected: all tests pass.

- [ ] **Step 6: Commit**

```bash
git add electron-app/renderer/assignments.js electron-app/renderer/index.html electron-app/test/assignments-model.test.js
git commit -m "feat: add RunQA assignment calendar model"
```

---

### Task 11: Add the personal Asignaciones calendar to RunQA

**Repository:** `Qa_test_ejec`

**Files:**
- Modify: `electron-app/renderer/index.html`
- Modify: `electron-app/renderer/renderer.js`
- Modify: `electron-app/renderer/styles.css`

**Interfaces:**
- Consumes: `window.qa.listAssignments({ from, to })` from Task 8.
- Consumes: `RunQaAssignments` from Task 10.
- Produces: `openAssignmentsDate(targetDate)`, `loadAssignments()`, `renderAssignments()`.

- [ ] **Step 1: Add the navigation shell and state without data loading**

Add a sidebar item with `data-screen="assignments"` and label **Asignaciones**. Extend state with:

```js
assignments: {
  cursor: { year: new Date().getFullYear(), month: new Date().getMonth() },
  selectedDate: null,
  occurrences: [],
  loading: false,
  error: null,
  requestId: 0,
},
```

Update `renderScreen()` so `assignments` is handled before the `!state.project` and empty-profile gates:

```js
if (state.screen === 'assignments') return renderAssignments();
if (!state.project) return renderEmptyProject();
```

- [ ] **Step 2: Implement range loading with stale-response protection**

Use the first and last cells returned by `monthGrid` as `from`/`to`. Increment `requestId`; only the latest response may mutate state. On `{ ok:false, code:'AUTH_REQUIRED'|'UNAUTHORIZED' }`, reload into the existing login flow. On network/server errors preserve current occurrences and set a Spanish error string.

```js
async function loadAssignments() {
  const view = state.assignments;
  const requestId = ++view.requestId;
  const weeks = RunQaAssignments.monthGrid(view.cursor.year, view.cursor.month);
  const range = { from: weeks[0][0].iso, to: weeks.at(-1).at(-1).iso };
  view.loading = true;
  view.error = null;
  renderAssignments();

  const res = await api.listAssignments(range);
  if (requestId !== view.requestId) return;
  view.loading = false;
  if (!res.ok) {
    if (res.code === 'AUTH_REQUIRED' || res.code === 'UNAUTHORIZED') return window.location.reload();
    view.error = res.error || 'No fue posible cargar tus asignaciones.';
  } else {
    view.occurrences = res.data || [];
  }
  renderAssignments();
}
```

- [ ] **Step 3: Render the approved calendar and day detail**

Render month previous/next/today controls, seven day columns, status dots and a side/detail panel. Each occurrence must show:

```text
title
projectName · moduleName (when present)
status label
notes (when present)
```

Do not add execute, project-switch or test-selection buttons. Provide loading opacity, `Sin asignaciones para este período`, connection error and `Reintentar` states. Use CSS classes prefixed `assignment-` to keep the existing renderer styles bounded.

- [ ] **Step 4: Implement date navigation**

```js
function openAssignmentsDate(targetDate) {
  const selection = RunQaAssignments.selectionForDate(targetDate);
  if (!selection) return;
  state.screen = 'assignments';
  state.assignments.cursor = selection.cursor;
  state.assignments.selectedDate = selection.selectedDate;
  setActiveNav('assignments');
  loadAssignments();
}
```

Extract/reuse `setActiveNav(screen)` from the sidebar click handler so programmatic navigation and manual clicks remain consistent.

- [ ] **Step 5: Extend the browser stub and perform a local smoke**

Add `listAssignments()` to `createBrowserStub()` returning
`{ ok:true, data:[...] }` with programmed, on-time, late, overdue and cancelled
fixtures for the current month. Change the stubbed backend user's role to `QA`.
Open `renderer/index.html` or run `npm start`; verify the view works with no
project selected and no profile configured.

- [ ] **Step 6: Run tests and commit**

Run: `npm test`

Expected: all Node tests pass.

```bash
git add electron-app/renderer/index.html electron-app/renderer/renderer.js electron-app/renderer/styles.css
git commit -m "feat: show personal assignments in RunQA"
```

---

### Task 12: Add the in-app notification bell and polling to RunQA

**Repository:** `Qa_test_ejec`

**Files:**
- Create: `electron-app/renderer/notifications.js`
- Create: `electron-app/test/notifications-model.test.js`
- Modify: `electron-app/renderer/index.html`
- Modify: `electron-app/renderer/renderer.js`
- Modify: `electron-app/renderer/styles.css`

**Interfaces:**
- Produces global/CommonJS `RunQaNotifications` with `unreadCount(items)`, `badgeText(count)` and `clickPlan(notification)`.
- Consumes notification IPC methods and `onOpenAssignmentDate` from Tasks 8–9.
- Consumes `openAssignmentsDate` from Task 11.

- [ ] **Step 1: Write failing notification-model tests**

```js
test('clickPlan abre targetDate y sólo solicita PATCH si está no leída', () => {
  assert.deepEqual(model.clickPlan({ read: false, targetDate: '2026-08-05' }), {
    targetDate: '2026-08-05',
    shouldMarkRead: true,
  });
  assert.equal(model.unreadCount([{ read: false }, { read: true }]), 1);
  assert.equal(model.badgeText(10), '9+');
});
```

Add invalid/null target assertions and a badge cap assertion (`10` renders `9+`).

- [ ] **Step 2: Run the test and confirm the helper is missing**

Run: `node --test test/notifications-model.test.js`

Expected: FAIL with `MODULE_NOT_FOUND`.

- [ ] **Step 3: Implement and load the pure helper**

Use the same UMD/CommonJS pattern as `assignments.js`, with no DOM access. Load `notifications.js` after `assignments.js` and before `renderer.js`.

- [ ] **Step 4: Add bell state and non-overlapping refresh**

Extend renderer state:

```js
notifications: [],
notificationsOpen: false,
notificationsError: null,
notificationsLoading: false,
notificationTimer: null,
```

Implement `refreshNotifications()` with a loading guard. Start it only after authenticated init, run immediately, every 60,000 ms and on `window.focus`; clear the interval on logout/before reload. Do not replace visible notifications when refresh fails.
Call `startNotificationPolling()` immediately after `state.auth` is accepted and
before awaiting GitHub/project preparation, so remote assignments are not held up
by repository setup. Keep the bell hidden while `state.auth` is null.

```js
async function refreshNotifications() {
  if (state.notificationsLoading) return;
  state.notificationsLoading = true;
  try {
    const res = await api.listNotifications({ unreadOnly: false });
    if (!res.ok) {
      if (res.code === 'AUTH_REQUIRED' || res.code === 'UNAUTHORIZED') return window.location.reload();
      state.notificationsError = res.error || 'No fue posible actualizar las notificaciones.';
      return;
    }
    state.notifications = res.data || [];
    state.notificationsError = null;
  } finally {
    state.notificationsLoading = false;
    renderNotificationBell();
  }
}

function startNotificationPolling() {
  refreshNotifications();
  clearInterval(state.notificationTimer);
  state.notificationTimer = setInterval(refreshNotifications, 60_000);
}
```

- [ ] **Step 5: Render and operate the bell**

Add a no-drag titlebar button before the native window controls. Render unread count, latest notifications, empty/error states and **Marcar todas**. For a click:

1. close the dropdown;
2. call `openAssignmentsDate(plan.targetDate)`;
3. PATCH only when unread;
4. update local `read` only after success;
5. retain unread state and show the inline error after failure.

Register:

```js
api.onOpenAssignmentDate(targetDate => openAssignmentsDate(targetDate));
```

so clicking the Windows toast focuses RunQA and opens the same date.

- [ ] **Step 6: Extend browser fixtures and verify polling cleanup**

Add stub methods for list/read/read-all and `onOpenAssignmentDate`. Confirm repeated focus events do not create additional intervals and an in-flight request prevents overlap.

- [ ] **Step 7: Run tests and commit**

Run:

```bash
node --test test/notifications-model.test.js
npm test
```

Expected: all tests pass.

```bash
git add electron-app/renderer/notifications.js electron-app/test/notifications-model.test.js electron-app/renderer/index.html electron-app/renderer/renderer.js electron-app/renderer/styles.css
git commit -m "feat: add assignment notifications to RunQA"
```

---

### Task 13: Verify the coordinated release and prepare RunQA 1.6.0

**Repositories:** all three

**Files:**
- Modify: `Qa_test_ejec/electron-app/package.json`
- Modify: `Qa_test_ejec/electron-app/package-lock.json`
- Modify: `Qa_test_ejec/electron-app/README.md`
- Verify only: backend/frontend/Electron production and test sources.

**Interfaces:**
- Consumes every task above.
- Produces a deployable backend and panel plus RunQA package version `1.6.0`.

- [ ] **Step 1: Scan current sources for removed roles and removed gateway**

Run:

```bash
rg -n 'QA_LEAD|QA_ANALYST|VIEWER' ReportRas_Backe/src Frontend_RasiReport/src '../TestQA/Qa_test_ejec/electron-app' -g '!**/node_modules/**' -g '!**/.wine-runqa/**'
rg -n 'ensureRuntime|runtime:check|runtime:openNodeDownload|Descargar Node.js|Verificando Node.js' '../TestQA/Qa_test_ejec/electron-app' -g '!**/node_modules/**' -g '!**/.wine-runqa/**'
```

Expected: both scans print no matches. Historical design documents are intentionally outside these source scans.

- [ ] **Step 2: Run backend verification**

Run from `ReportRas_Backe`:

```bash
mvn test
git diff --check
```

Expected: BUILD SUCCESS and no whitespace errors.

- [ ] **Step 3: Run web-panel verification**

Run from `Frontend_RasiReport`:

```bash
npm test
npm run build
git diff --check
```

Expected: all Vitest tests pass, Vite build succeeds and no whitespace errors exist.

- [ ] **Step 4: Run RunQA verification**

Run from `Qa_test_ejec/electron-app`:

```bash
npm test
npm run dist -- --linux dir
```

Expected: all Node tests pass and Electron Builder creates an unpacked Linux artifact without altering application behavior. Windows packaging remains covered by the release workflow.

- [ ] **Step 5: Execute the manual acceptance flow against the deployed backend**

1. Before deploying the backend, apply `migrations/2026-08-05-dos-roles.sql`.
2. Still before deploying the backend, apply `migrations/2026-08-05-destinos-notificaciones.sql`; the new enum values and destination columns must exist before lifecycle notifications can be written.
3. Deploy backend, confirm `/api/health` returns 200, and verify the notification columns, enum constraint and backfill.
4. Deploy the panel and log in as Infra.
5. Assign one non-recurring date to the QA; confirm RunQA shows one internal notification and one native popup.
6. Click the popup; confirm **Asignaciones** opens on the exact date.
7. Change the date; confirm an internal update appears and no native popup appears.
8. On the assigned day, run the sweep job in the normal schedule/test environment; confirm one due-today internal notification and one native popup.
9. Cancel/reactivate; confirm internal entries and calendar status without native popups.
10. Restart RunQA; confirm already shown native alerts do not repeat and no Node/npm gateway appears.

- [ ] **Step 6: Bump RunQA to the minor release**

Run from `Qa_test_ejec/electron-app`:

```bash
npm run version:minor
```

Expected: both package files change from `1.5.1` to `1.6.0`. Update README examples that still identify the current release as 1.5.x.

- [ ] **Step 7: Commit release metadata only**

```bash
git add electron-app/package.json electron-app/package-lock.json electron-app/README.md
git commit -m "release: RunQA 1.6.0"
```

- [ ] **Step 8: Review repository boundaries before any push**

Run:

```bash
git -C ReportRas_Backe status --short --branch
git -C Frontend_RasiReport status --short --branch
git -C '../TestQA/Qa_test_ejec' status --short --branch
```

Expected: only intentional commits/files belong to the feature; the pre-existing untracked Electron files remain uncommitted. Pushing, tagging, releasing and production migration execution require the user's explicit deployment instruction at handoff time.
