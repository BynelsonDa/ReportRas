# Módulo Ejecución: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the "Ejecución" module — a big calendar where `QA_LEAD`/`INFRA` schedule recurring test executions per user, the panel tracks compliance automatically (on time / late / missed) by matching real `TestRun` submissions, and everyone gets in-panel notifications.

**Architecture:** Backend adds three JPA entities (`ExecutionSchedule` the recurring "recipe", `ExecutionOccurrence` one row per concrete due date, `Notification`), a pure date-math class that expands a schedule into due dates, a daily `@Scheduled` job that materializes occurrences/flags overdue ones/sends reminders, and a hook in the existing RunQA ingest path that closes the oldest pending occurrence when a matching `TestRun` arrives. Frontend adds one new tab with a month-grid calendar, a day-detail slide-over (reusing the existing slide-over pattern from `RunDetailPanel.jsx`) to create schedules, and a notification bell in `TopBar`.

**Tech Stack:** Spring Boot 3.2.5 / Java 17, Spring Data JPA, Spring Security (JWT), PostgreSQL (H2 in tests). React 18 (no router — tab-based nav via `AppContext`), Vite, Vitest, plain `fetch` via `apiFetch`. No new dependencies.

## Global Constraints

- Full context: `docs/superpowers/specs/2026-08-03-modulo-ejecucion-design.md` is the approved spec. This plan implements it with **two clarifications resolved during planning** (read before starting):
  1. **No hard `DELETE` for schedules.** The spec's `ExecutionOccurrence` rows must survive after a schedule is removed (they're the compliance history), but `ExecutionOccurrence.schedule` is a required FK — a real SQL `DELETE` of the parent would either orphan history or violate the FK. Resolution: **there is no `DELETE /api/executions/{id}`.** `PATCH /api/executions/{id}/active` (`{"active": false}`) is the only "remove" action — it cancels future un-fulfilled occurrences and keeps the schedule row (and all history) intact. The frontend button is labeled "Pausar", not "Eliminar".
  2. **Three small reference-data endpoints not in the original spec, needed by the scheduling form:** `GET /api/executions/projects`, `GET /api/executions/assignable-users`, `GET /api/modules/by-project/{projectId}`. Reason: `GET /api/users` (which would otherwise supply the assignee dropdown) is INFRA-only per `SecurityConfig.java:58` and `SecurityRulesTest.elLeadYaNoPuedeGestionarUsuarios` — a `QA_LEAD` scheduling an execution can't call it. No endpoint at all lists `Project` entities today. These are additive, read-only, and don't touch existing security rules.
- Follow existing project conventions exactly (see `CLAUDE.md`): `Controller → Service (interface) → ServiceImpl → Repository`, DTOs as static classes inside `Dtos.java`, `ApiResponse<T>` wrapper, `ResourceNotFoundException` → 404, `BadRequestException` → 400 (both handled by the existing `GlobalExceptionHandler` — do not add new exception handlers).
- Security rules live in `SecurityConfig.java` as URL matchers, not `@PreAuthorize` (that's the dominant pattern in this codebase — `RunController`'s class-level `@PreAuthorize` is the exception, not the rule to copy).
- `INFRA` inherits every `QA_LEAD` authority via `UserRole.impliedRoles()` — a matcher written as `hasRole('QA_LEAD')` already admits `INFRA`. Never write a separate `INFRA` matcher for something `QA_LEAD` can already do.
- Backend tests: JUnit 5 + AssertJ (`assertThat`), `@SpringBootTest @ActiveProfiles("test") @Import(TestSupport.class)` for anything touching the DB or Spring context, `@Transactional` on the test class so each test rolls back. Pure-logic classes (no Spring dependency) get plain JUnit tests with no Spring annotations at all — see `TestIdParserTest.java`.
- `@WithMockUser(roles = {...})` does **not** go through `QaUserDetailsService`, so it does not expand the role hierarchy — list every implied role explicitly in security tests (see `SecurityRulesTest.java` for the pattern).
- Frontend: plain inline `style={{...}}` objects (no CSS framework), controlled-input forms, the `vigente` boolean-flag pattern in `useEffect` to avoid setting state after unmount (see `UsersTab.jsx`). Only pure-logic modules get Vitest tests in this codebase today (`access.test.js`) — API client wrappers and React components are not unit-tested; do not add a testing-library dependency to change that.
- Run backend tests with `mvn test -Dtest=ClassName` (or no `-Dtest` for the whole suite) from `ReportRas_Backe/`. Run frontend tests with `npm test` (or `npx vitest run path/to/file.test.js`) from `Frontend_RasiReport/`.

---

## Task 1: Enums + entities (`ExecutionSchedule`, `ExecutionOccurrence`, `Notification`)

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/enums/RecurrenceType.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/enums/OccurrenceStatus.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/enums/NotificationType.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/entity/ExecutionSchedule.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/entity/ExecutionOccurrence.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/entity/Notification.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/entity/ExecutionEntitiesBuilderTest.java`

**Interfaces:**
- Produces: `ExecutionSchedule` (fields: `id, project:Project, module:QaModule, assignedTo:User, title:String, notes:String, recurrenceType:RecurrenceType, weekdays:Set<DayOfWeek>, dayOfMonth:Integer, intervalDays:Integer, startDate:LocalDate, endDate:LocalDate, active:boolean, createdBy:User, createdAt, updatedAt`), `ExecutionOccurrence` (fields: `id, schedule:ExecutionSchedule, dueDate:LocalDate, project:Project, module:QaModule, assignedTo:User, status:OccurrenceStatus, fulfilledByRun:TestRun, fulfilledAt:LocalDateTime, notifiedDueAt:LocalDateTime, notifiedOverdueAt:LocalDateTime`), `Notification` (fields: `id, recipient:User, type:NotificationType, title:String, message:String, occurrence:ExecutionOccurrence, read:boolean, createdAt`). All used by every later task.

- [ ] **Step 1: Create the three enums**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/enums/RecurrenceType.java`:
```java
package com.royalnet.qareports.enums;

public enum RecurrenceType {
    ONCE,
    WEEKLY,
    MONTHLY,
    CUSTOM_INTERVAL
}
```

`ReportRas_Backe/src/main/java/com/royalnet/qareports/enums/OccurrenceStatus.java`:
```java
package com.royalnet.qareports.enums;

public enum OccurrenceStatus {
    SCHEDULED,
    ON_TIME,
    LATE,
    OVERDUE,
    CANCELLED
}
```

`ReportRas_Backe/src/main/java/com/royalnet/qareports/enums/NotificationType.java`:
```java
package com.royalnet.qareports.enums;

public enum NotificationType {
    EXECUTION_DUE_TODAY,
    EXECUTION_OVERDUE
}
```

- [ ] **Step 2: Create `ExecutionSchedule`**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/entity/ExecutionSchedule.java`:
```java
package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.RecurrenceType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * La "receta" recurrente de una ejecución programada. Ver ExecutionOccurrence
 * para las fechas concretas que genera — editar este schedule no reescribe
 * las ocurrencias ya generadas (ver OccurrenceMaterializer).
 */
@Entity
@Table(name = "execution_schedules")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExecutionSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_id")
    private QaModule module;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_to", nullable = false)
    private User assignedTo;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 500)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "recurrence_type", nullable = false)
    private RecurrenceType recurrenceType;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "execution_schedule_weekdays", joinColumns = @JoinColumn(name = "schedule_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "weekday")
    @Builder.Default
    private Set<DayOfWeek> weekdays = new HashSet<>();

    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "interval_days")
    private Integer intervalDays;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
```

- [ ] **Step 3: Create `ExecutionOccurrence`**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/entity/ExecutionOccurrence.java`:
```java
package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.OccurrenceStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Una fecha concreta generada a partir de un ExecutionSchedule. Copia proyecto,
 * módulo y asignado del schedule al momento de generarse: si el schedule se
 * edita después, este historial no se reescribe.
 */
@Entity
@Table(name = "execution_occurrences",
       uniqueConstraints = @UniqueConstraint(name = "uk_occurrence_schedule_date", columnNames = {"schedule_id", "due_date"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExecutionOccurrence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private ExecutionSchedule schedule;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_id")
    private QaModule module;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_to", nullable = false)
    private User assignedTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private OccurrenceStatus status = OccurrenceStatus.SCHEDULED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fulfilled_by_run_id")
    private TestRun fulfilledByRun;

    private LocalDateTime fulfilledAt;

    private LocalDateTime notifiedDueAt;

    private LocalDateTime notifiedOverdueAt;
}
```

- [ ] **Step 4: Create `Notification`**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/entity/Notification.java`:
```java
package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.NotificationType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "notifications")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 500)
    private String message;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "occurrence_id")
    private ExecutionOccurrence occurrence;

    @Column(nullable = false)
    @Builder.Default
    private boolean read = false;

    @CreationTimestamp
    private LocalDateTime createdAt;
}
```

- [ ] **Step 5: Write the builder-default test**

This project was bitten before by Lombok silently ignoring `@Builder.Default` (see `UserBuilderTest.java`) — write the same style of regression test for the two new defaulted booleans/enum.

`ReportRas_Backe/src/test/java/com/royalnet/qareports/entity/ExecutionEntitiesBuilderTest.java`:
```java
package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionEntitiesBuilderTest {

    @Test
    void unScheduleNuevoNaceActivo() {
        ExecutionSchedule s = ExecutionSchedule.builder()
                .recurrenceType(RecurrenceType.ONCE)
                .startDate(LocalDate.now())
                .build();

        assertThat(s.isActive()).isTrue();
        assertThat(s.getWeekdays()).isEmpty();
    }

    @Test
    void unaOcurrenciaNuevaNaceProgramada() {
        ExecutionOccurrence o = ExecutionOccurrence.builder()
                .dueDate(LocalDate.now())
                .build();

        assertThat(o.getStatus()).isEqualTo(OccurrenceStatus.SCHEDULED);
    }

    @Test
    void unaNotificacionNuevaNaceNoLeida() {
        Notification n = Notification.builder().title("x").message("y").build();

        assertThat(n.isRead()).isFalse();
    }
}
```

- [ ] **Step 6: Run the test**

Run: `mvn test -Dtest=ExecutionEntitiesBuilderTest` (from `ReportRas_Backe/`)
Expected: 3 tests PASS. (Compiling this file also proves the enums/entities from Steps 1-4 compile.)

- [ ] **Step 7: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/enums/RecurrenceType.java \
        src/main/java/com/royalnet/qareports/enums/OccurrenceStatus.java \
        src/main/java/com/royalnet/qareports/enums/NotificationType.java \
        src/main/java/com/royalnet/qareports/entity/ExecutionSchedule.java \
        src/main/java/com/royalnet/qareports/entity/ExecutionOccurrence.java \
        src/main/java/com/royalnet/qareports/entity/Notification.java \
        src/test/java/com/royalnet/qareports/entity/ExecutionEntitiesBuilderTest.java
git commit -m "feat: add ExecutionSchedule, ExecutionOccurrence and Notification entities"
```

---

## Task 2: Repositories

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/ExecutionScheduleRepository.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/ExecutionOccurrenceRepository.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/NotificationRepository.java`
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/UserRepository.java`
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/QaModuleRepository.java`

**Interfaces:**
- Consumes: entities from Task 1.
- Produces: `ExecutionScheduleRepository.findByActiveTrue(): List<ExecutionSchedule>`; `ExecutionOccurrenceRepository` with `findByDueDateBetweenOrderByDueDateAsc`, `findByScheduleAndDueDateGreaterThanEqualAndStatus`, `findByScheduleOrderByDueDateDesc`, `findByDueDateBeforeAndStatus`, `findByDueDateAndStatus`, `findByAssignedToAndProjectAndStatusInOrderByDueDateAsc`, `existsByScheduleAndDueDate`; `NotificationRepository` with `findByRecipientOrderByCreatedAtDesc`, `findByRecipientAndReadFalseOrderByCreatedAtDesc`; `UserRepository.findByActiveTrueAndRoleIn(List<UserRole>): List<User>`; `QaModuleRepository.findByProjectOrderByNameAsc(Project): List<QaModule>`. All used by Tasks 4-11.

- [ ] **Step 1: Create `ExecutionScheduleRepository`**

```java
package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExecutionScheduleRepository extends JpaRepository<ExecutionSchedule, Long> {
    List<ExecutionSchedule> findByActiveTrue();
}
```

- [ ] **Step 2: Create `ExecutionOccurrenceRepository`**

```java
package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface ExecutionOccurrenceRepository extends JpaRepository<ExecutionOccurrence, Long> {

    List<ExecutionOccurrence> findByDueDateBetweenOrderByDueDateAsc(LocalDate from, LocalDate to);

    List<ExecutionOccurrence> findByScheduleAndDueDateGreaterThanEqualAndStatus(
            ExecutionSchedule schedule, LocalDate fromDate, OccurrenceStatus status);

    List<ExecutionOccurrence> findByScheduleOrderByDueDateDesc(ExecutionSchedule schedule);

    List<ExecutionOccurrence> findByDueDateBeforeAndStatus(LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByDueDateAndStatus(LocalDate date, OccurrenceStatus status);

    List<ExecutionOccurrence> findByAssignedToAndProjectAndStatusInOrderByDueDateAsc(
            User assignedTo, Project project, List<OccurrenceStatus> statuses);

    boolean existsByScheduleAndDueDate(ExecutionSchedule schedule, LocalDate dueDate);
}
```

- [ ] **Step 3: Create `NotificationRepository`**

```java
package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Notification;
import com.royalnet.qareports.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByRecipientOrderByCreatedAtDesc(User recipient);
    List<Notification> findByRecipientAndReadFalseOrderByCreatedAtDesc(User recipient);
}
```

- [ ] **Step 4: Add a method to `UserRepository`**

In `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/UserRepository.java`, add the import and method:
```java
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    List<User> findByActiveTrueAndRoleIn(List<UserRole> roles);
}
```

- [ ] **Step 5: Add a method to `QaModuleRepository`**

In `ReportRas_Backe/src/main/java/com/royalnet/qareports/repository/QaModuleRepository.java`, add inside the interface (any position):
```java
    List<QaModule> findByProjectOrderByNameAsc(Project project);
```
(`Project` and `List` are already imported in this file.)

- [ ] **Step 6: Compile to verify**

Run: `mvn compile` (from `ReportRas_Backe/`)
Expected: BUILD SUCCESS.

- [ ] **Step 7: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/repository/
git commit -m "feat: add repositories for execution scheduling and notifications"
```

---

## Task 3: DTOs

**Files:**
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/dto/Dtos.java`

**Interfaces:**
- Consumes: `RecurrenceType`, `OccurrenceStatus`, `NotificationType` (Task 1).
- Produces: `ScheduleRequest`, `ScheduleView`, `OccurrenceView`, `NotificationView`, `ModuleOptionResponse`, `AssignableUserView` — used by every service/controller task below. Also reuses existing `SetActiveRequest` and `RunProjectRef`.

- [ ] **Step 1: Add imports**

At the top of `Dtos.java`, extend the existing import block:
```java
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.NotificationType;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.ProjectType;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
```

- [ ] **Step 2: Add `ModuleOptionResponse`**

Add right after the existing `ModuleResponse` class (in the `// ─── Module ──` section):
```java
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ModuleOptionResponse {
        private Long id;
        private String name;
    }
```

- [ ] **Step 3: Add the execution DTOs**

Add a new section after `// ─── Stats ──` and before `// ─── Ingesta ──`:
```java
    // ─── Ejecuciones programadas ─────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ScheduleRequest {
        @NotNull private Long projectId;
        private Long moduleId;
        @NotNull private Long assignedToId;
        @NotBlank @Size(max = 150) private String title;
        @Size(max = 500) private String notes;
        @NotNull private RecurrenceType recurrenceType;
        private Set<DayOfWeek> weekdays;
        @Min(1) @Max(31) private Integer dayOfMonth;
        @Min(1) private Integer intervalDays;
        @NotNull private LocalDate startDate;
        private LocalDate endDate;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ScheduleView {
        private Long id;
        private Long projectId;
        private String projectName;
        private Long moduleId;
        private String moduleName;
        private Long assignedToId;
        private String assignedToName;
        private String title;
        private String notes;
        private RecurrenceType recurrenceType;
        private Set<DayOfWeek> weekdays;
        private Integer dayOfMonth;
        private Integer intervalDays;
        private LocalDate startDate;
        private LocalDate endDate;
        private boolean active;
        private String createdByName;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class OccurrenceView {
        private Long id;
        private LocalDate dueDate;
        private Long scheduleId;
        private String title;
        private Long projectId;
        private String projectName;
        private Long moduleId;
        private String moduleName;
        private Long assignedToId;
        private String assignedToName;
        private OccurrenceStatus status;
        private Long fulfilledByRunId;
        private LocalDateTime fulfilledAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AssignableUserView {
        private Long id;
        private String username;
        private String fullName;
    }

    // ─── Notificaciones ──────────────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class NotificationView {
        private Long id;
        private NotificationType type;
        private String title;
        private String message;
        private Long occurrenceId;
        private boolean read;
        private LocalDateTime createdAt;
    }
```

- [ ] **Step 4: Compile to verify**

Run: `mvn compile` (from `ReportRas_Backe/`)
Expected: BUILD SUCCESS.

- [ ] **Step 5: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/dto/Dtos.java
git commit -m "feat: add DTOs for execution scheduling and notifications"
```

---

## Task 4: Module options endpoint (`GET /api/modules/by-project/{projectId}`)

This is the module dropdown used by the scheduling form (see Global Constraints, clarification #2). It's module-domain, so it belongs in the existing `ModuleController`/`QaModuleService`.

**Files:**
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/QaModuleService.java`
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/QaModuleServiceImpl.java`
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/controller/ModuleController.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/controller/ModuleOptionsTest.java`

**Interfaces:**
- Consumes: `ModuleOptionResponse` (Task 3), `QaModuleRepository.findByProjectOrderByNameAsc` (Task 2).
- Produces: `GET /api/modules/by-project/{projectId}` → `ApiResponse<List<ModuleOptionResponse>>`. Consumed by the frontend module dropdown (Task 19).

- [ ] **Step 1: Add the method to `QaModuleService`**

In `QaModuleService.java`, add to the interface:
```java
    List<ModuleOptionResponse> getModuleOptionsByProject(Long projectId);
```

- [ ] **Step 2: Implement it in `QaModuleServiceImpl`**

Add `ProjectRepository` to the constructor fields (near the top of the class, alongside the existing `moduleRepository`, `fileRepository`, `userRepository`, `driveService`):
```java
    private final ProjectRepository projectRepository;
```
Add the import:
```java
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.repository.ProjectRepository;
```
Add the method (anywhere among the other `@Override` methods):
```java
    @Override
    @Transactional(readOnly = true)
    public List<ModuleOptionResponse> getModuleOptionsByProject(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Proyecto no encontrado"));
        return moduleRepository.findByProjectOrderByNameAsc(project).stream()
                .map(m -> ModuleOptionResponse.builder().id(m.getId()).name(m.getName()).build())
                .toList();
    }
```

- [ ] **Step 3: Add the endpoint to `ModuleController`**

Add to `ModuleController.java` (any position among the other `@GetMapping` methods):
```java
    // GET /api/modules/by-project/{projectId} — opciones livianas para selects (las usa el módulo Ejecución)
    @GetMapping("/by-project/{projectId}")
    public ResponseEntity<ApiResponse<List<ModuleOptionResponse>>> getModuleOptions(@PathVariable Long projectId) {
        return ResponseEntity.ok(ApiResponse.ok(moduleService.getModuleOptionsByProject(projectId)));
    }
```
(`ModuleOptionResponse` comes in via the existing `import com.royalnet.qareports.dto.Dtos.*;`.)

- [ ] **Step 4: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/controller/ModuleOptionsTest.java`:
```java
package com.royalnet.qareports.controller;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.QaModuleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class ModuleOptionsTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private QaModuleRepository moduleRepository;

    @Test
    @WithMockUser(roles = {"VIEWER"})
    void devuelveSoloLosModulosDeEseProyecto() throws Exception {
        Project p1 = projectRepository.save(Project.builder().name("P1").repoUrl("https://git/opt1").build());
        Project p2 = projectRepository.save(Project.builder().name("P2").repoUrl("https://git/opt2").build());
        moduleRepository.save(QaModule.builder().project(p1).name("login").status(ModuleStatus.NOT_STARTED).coverage(0).build());
        moduleRepository.save(QaModule.builder().project(p2).name("cobros").status(ModuleStatus.NOT_STARTED).coverage(0).build());

        mvc.perform(get("/api/modules/by-project/" + p1.getId()))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.length()").value(1))
           .andExpect(jsonPath("$.data[0].name").value("login"));
    }

    @Test
    @WithMockUser(roles = {"VIEWER"})
    void unProyectoInexistenteDaNotFound() throws Exception {
        mvc.perform(get("/api/modules/by-project/999999"))
           .andExpect(status().isNotFound());
    }
}
```

- [ ] **Step 5: Run the test**

Run: `mvn test -Dtest=ModuleOptionsTest` (from `ReportRas_Backe/`)
Expected: 2 tests PASS. (This also proves `GET /api/modules/**` already permits any authenticated role — no `SecurityConfig` change needed for this endpoint.)

- [ ] **Step 6: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/service/QaModuleService.java \
        src/main/java/com/royalnet/qareports/service/impl/QaModuleServiceImpl.java \
        src/main/java/com/royalnet/qareports/controller/ModuleController.java \
        src/test/java/com/royalnet/qareports/controller/ModuleOptionsTest.java
git commit -m "feat: add module options endpoint for the execution scheduling form"
```

---

## Task 5: `OccurrenceGenerator` (pure recurrence math)

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/OccurrenceGenerator.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/service/OccurrenceGeneratorTest.java`

**Interfaces:**
- Consumes: `ExecutionSchedule` (Task 1).
- Produces: `OccurrenceGenerator.datesInRange(ExecutionSchedule schedule, LocalDate rangeFrom, LocalDate rangeTo): List<LocalDate>` — used by Task 6 (`OccurrenceMaterializer`).

This is the trickiest logic in the plan — it has no Spring dependency, so it's tested directly with no context startup, same as `TestIdParser`.

- [ ] **Step 1: Write the failing tests**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/service/OccurrenceGeneratorTest.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.RecurrenceType;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OccurrenceGeneratorTest {

    private ExecutionSchedule.ExecutionScheduleBuilder base() {
        return ExecutionSchedule.builder().recurrenceType(RecurrenceType.ONCE);
    }

    @Test
    void unaVezSoloDevuelveLaFechaSiCaeDentroDelRango() {
        ExecutionSchedule s = base().startDate(LocalDate.of(2026, 8, 10)).build();

        assertThat(OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31)))
                .containsExactly(LocalDate.of(2026, 8, 10));

        assertThat(OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30)))
                .isEmpty();
    }

    @Test
    void semanalDevuelveSoloLosDiasElegidosEnOrdenCronologico() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.WEEKLY)
                .startDate(LocalDate.of(2026, 8, 1))
                .weekdays(Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 14));

        assertThat(fechas).allMatch(d -> d.getDayOfWeek() == DayOfWeek.MONDAY || d.getDayOfWeek() == DayOfWeek.WEDNESDAY);
        assertThat(fechas).containsExactly(
                LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 5),
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 12));
    }

    @Test
    void mensualUsaElUltimoDiaDelMesCuandoElElegidoNoExiste() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.MONTHLY)
                .startDate(LocalDate.of(2026, 1, 1))
                .dayOfMonth(31)
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 28));

        // Enero tiene 31: cae en el 31. Febrero 2026 no es bisiesto y tiene 28:
        // el día 31 no existe, así que cae en el último día del mes.
        assertThat(fechas).containsExactly(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28));
    }

    @Test
    void cadaNDiasArrancaEnElPrimerCicloDentroDelRangoSinRepetirDesdeElInicio() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.CUSTOM_INTERVAL)
                .startDate(LocalDate.of(2026, 8, 1))
                .intervalDays(3)
                .build();

        // El ciclo real es 1, 4, 7, 10, 13, 16... El rango consultado arranca
        // justo en el 10: no debe devolver nada anterior a esa fecha.
        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 16));

        assertThat(fechas).containsExactly(
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 16));
    }

    @Test
    void laFechaDeFinCortaLaGeneracion() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.WEEKLY)
                .startDate(LocalDate.of(2026, 8, 1))
                .endDate(LocalDate.of(2026, 8, 5))
                .weekdays(Set.of(DayOfWeek.MONDAY))
                .build();

        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));

        // Sin end_date el próximo lunes sería el 10; con end_date=5 no debe aparecer.
        assertThat(fechas).containsExactly(LocalDate.of(2026, 8, 3));
    }

    @Test
    void unRangoCompletamenteAnteriorAlInicioNoDevuelveNada() {
        ExecutionSchedule s = base()
                .recurrenceType(RecurrenceType.WEEKLY)
                .startDate(LocalDate.of(2026, 8, 15))
                .weekdays(Set.of(DayOfWeek.MONDAY))
                .build();

        assertThat(OccurrenceGenerator.datesInRange(s, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10))).isEmpty();
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `mvn test -Dtest=OccurrenceGeneratorTest` (from `ReportRas_Backe/`)
Expected: compile error — `OccurrenceGenerator` doesn't exist yet.

- [ ] **Step 3: Implement `OccurrenceGenerator`**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/OccurrenceGenerator.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionSchedule;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula las fechas de vencimiento que le corresponden a un ExecutionSchedule
 * dentro de un rango. Sin estado, sin Spring: se prueba directo.
 */
public final class OccurrenceGenerator {

    private OccurrenceGenerator() {}

    public static List<LocalDate> datesInRange(ExecutionSchedule schedule, LocalDate rangeFrom, LocalDate rangeTo) {
        LocalDate windowFrom = schedule.getStartDate().isAfter(rangeFrom) ? schedule.getStartDate() : rangeFrom;
        LocalDate cap = (schedule.getEndDate() != null && schedule.getEndDate().isBefore(rangeTo))
                ? schedule.getEndDate() : rangeTo;

        List<LocalDate> dates = new ArrayList<>();
        if (windowFrom.isAfter(cap)) return dates;

        switch (schedule.getRecurrenceType()) {
            case ONCE -> {
                LocalDate d = schedule.getStartDate();
                if (!d.isBefore(windowFrom) && !d.isAfter(cap)) dates.add(d);
            }
            case WEEKLY -> {
                for (LocalDate d = windowFrom; !d.isAfter(cap); d = d.plusDays(1)) {
                    if (schedule.getWeekdays().contains(d.getDayOfWeek())) dates.add(d);
                }
            }
            case MONTHLY -> {
                YearMonth m = YearMonth.from(windowFrom);
                YearMonth last = YearMonth.from(cap);
                while (!m.isAfter(last)) {
                    int day = Math.min(schedule.getDayOfMonth(), m.lengthOfMonth());
                    LocalDate d = m.atDay(day);
                    if (!d.isBefore(windowFrom) && !d.isAfter(cap)) dates.add(d);
                    m = m.plusMonths(1);
                }
            }
            case CUSTOM_INTERVAL -> {
                long stepDays = schedule.getIntervalDays();
                long daysBeforeWindow = ChronoUnit.DAYS.between(schedule.getStartDate(), windowFrom);
                long stepsToSkip = daysBeforeWindow > 0 ? (daysBeforeWindow + stepDays - 1) / stepDays : 0;
                for (LocalDate d = schedule.getStartDate().plusDays(stepsToSkip * stepDays); !d.isAfter(cap); d = d.plusDays(stepDays)) {
                    if (!d.isBefore(windowFrom)) dates.add(d);
                }
            }
        }
        return dates;
    }
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `mvn test -Dtest=OccurrenceGeneratorTest` (from `ReportRas_Backe/`)
Expected: 6 tests PASS.

- [ ] **Step 5: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/service/OccurrenceGenerator.java \
        src/test/java/com/royalnet/qareports/service/OccurrenceGeneratorTest.java
git commit -m "feat: add pure recurrence date generator"
```

---

## Task 6: `OccurrenceMaterializer` (turns a schedule into occurrence rows)

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/OccurrenceMaterializer.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/service/OccurrenceMaterializerTest.java`

**Interfaces:**
- Consumes: `OccurrenceGenerator.datesInRange` (Task 5), `ExecutionOccurrenceRepository` (Task 2).
- Produces: `OccurrenceMaterializer.extendWindow(ExecutionSchedule): void` (idempotent — inserts only missing dates in the next 90 days), `OccurrenceMaterializer.regenerateFuture(ExecutionSchedule): void` (deletes future un-fulfilled `SCHEDULED` occurrences, then calls `extendWindow`). Used by Task 7 (`ExecutionScheduleServiceImpl`) and Task 10 (`ExecutionSweepJob`).

- [ ] **Step 1: Implement `OccurrenceMaterializer`**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/OccurrenceMaterializer.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Convierte un ExecutionSchedule en filas ExecutionOccurrence dentro de una
 * ventana móvil. Idempotente: nunca duplica una fecha ya generada (la unique
 * constraint schedule_id+due_date es el respaldo si esto fallara).
 */
@Component
@RequiredArgsConstructor
@Transactional
public class OccurrenceMaterializer {

    public static final int WINDOW_DAYS = 90;

    private final ExecutionOccurrenceRepository occurrenceRepository;

    public void extendWindow(ExecutionSchedule schedule) {
        LocalDate hoy = LocalDate.now();
        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(schedule, hoy, hoy.plusDays(WINDOW_DAYS));
        for (LocalDate fecha : fechas) {
            if (occurrenceRepository.existsByScheduleAndDueDate(schedule, fecha)) continue;
            occurrenceRepository.save(ExecutionOccurrence.builder()
                    .schedule(schedule)
                    .dueDate(fecha)
                    .project(schedule.getProject())
                    .module(schedule.getModule())
                    .assignedTo(schedule.getAssignedTo())
                    .status(OccurrenceStatus.SCHEDULED)
                    .build());
        }
    }

    public void regenerateFuture(ExecutionSchedule schedule) {
        LocalDate hoy = LocalDate.now();
        List<ExecutionOccurrence> futurasPendientes = occurrenceRepository
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, hoy, OccurrenceStatus.SCHEDULED);
        occurrenceRepository.deleteAll(futurasPendientes);
        extendWindow(schedule);
    }
}
```

- [ ] **Step 2: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/service/OccurrenceMaterializerTest.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class OccurrenceMaterializerTest {

    @Autowired private OccurrenceMaterializer materializer;
    @Autowired private ExecutionScheduleRepository schedules;
    @Autowired private ExecutionOccurrenceRepository occurrences;
    @Autowired private ProjectRepository projects;
    @Autowired private UserRepository users;

    private ExecutionSchedule crearSchedule() {
        Project p = projects.save(Project.builder().name("Proyecto X").repoUrl("https://git/mat-" + System.nanoTime()).build());
        User asignado = users.save(User.builder().username("qa-" + System.nanoTime()).email(System.nanoTime() + "@royalnet.com")
                .password("hash").fullName("QA Uno").role(UserRole.QA_ANALYST).build());

        return schedules.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).title("Regresión")
                .recurrenceType(RecurrenceType.WEEKLY)
                .weekdays(Set.of(DayOfWeek.MONDAY))
                .startDate(LocalDate.now())
                .build());
    }

    @Test
    void generaOcurrenciasDentroDeLaVentanaYNoLasDuplicaAlLlamarDosVeces() {
        ExecutionSchedule s = crearSchedule();

        materializer.extendWindow(s);
        int primeraVez = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(s, LocalDate.now(), OccurrenceStatus.SCHEDULED).size();
        assertThat(primeraVez).isGreaterThan(0);

        materializer.extendWindow(s);
        int segundaVez = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(s, LocalDate.now(), OccurrenceStatus.SCHEDULED).size();
        assertThat(segundaVez).isEqualTo(primeraVez);
    }

    @Test
    void regenerarFuturoConservaLasOcurrenciasYaCumplidas() {
        ExecutionSchedule s = crearSchedule();
        materializer.extendWindow(s);

        ExecutionOccurrence unaFutura = occurrences
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(s, LocalDate.now(), OccurrenceStatus.SCHEDULED).get(0);
        unaFutura.setStatus(OccurrenceStatus.ON_TIME);
        occurrences.save(unaFutura);

        materializer.regenerateFuture(s);

        var recargada = occurrences.findById(unaFutura.getId());
        assertThat(recargada).isPresent();
        assertThat(recargada.get().getStatus()).isEqualTo(OccurrenceStatus.ON_TIME);
    }
}
```

- [ ] **Step 3: Run the tests**

Run: `mvn test -Dtest=OccurrenceMaterializerTest` (from `ReportRas_Backe/`)
Expected: 2 tests PASS.

- [ ] **Step 4: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/service/OccurrenceMaterializer.java \
        src/test/java/com/royalnet/qareports/service/OccurrenceMaterializerTest.java
git commit -m "feat: add OccurrenceMaterializer to generate occurrences from schedules"
```

---

## Task 7: `ExecutionScheduleService` (CRUD + reference-data lookups)

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/ExecutionScheduleService.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java`

**Interfaces:**
- Consumes: `OccurrenceMaterializer` (Task 6), DTOs from Task 3, repositories from Task 2.
- Produces: `ExecutionScheduleService` with `createSchedule(ScheduleRequest, String username): ScheduleView`, `updateSchedule(Long, ScheduleRequest): ScheduleView`, `setActive(Long, boolean): ScheduleView`, `listSchedules(Long projectId, Long assignedToId): List<ScheduleView>`, `listOccurrences(LocalDate from, LocalDate to): List<OccurrenceView>`, `listProjects(): List<RunProjectRef>`, `listAssignableUsers(): List<AssignableUserView>`. Used by Task 11 (`ExecutionController`).

- [ ] **Step 1: Create the service interface**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/ExecutionScheduleService.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.*;

import java.time.LocalDate;
import java.util.List;

public interface ExecutionScheduleService {
    ScheduleView createSchedule(ScheduleRequest request, String username);
    ScheduleView updateSchedule(Long id, ScheduleRequest request);
    ScheduleView setActive(Long id, boolean active);
    List<ScheduleView> listSchedules(Long projectId, Long assignedToId);
    List<OccurrenceView> listOccurrences(LocalDate from, LocalDate to);
    List<RunProjectRef> listProjects();
    List<AssignableUserView> listAssignableUsers();
}
```

- [ ] **Step 2: Implement it**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java`:
```java
package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.*;
import com.royalnet.qareports.service.ExecutionScheduleService;
import com.royalnet.qareports.service.OccurrenceMaterializer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional
public class ExecutionScheduleServiceImpl implements ExecutionScheduleService {

    private final ExecutionScheduleRepository scheduleRepository;
    private final ExecutionOccurrenceRepository occurrenceRepository;
    private final ProjectRepository projectRepository;
    private final QaModuleRepository moduleRepository;
    private final UserRepository userRepository;
    private final OccurrenceMaterializer materializer;

    @Override
    public ScheduleView createSchedule(ScheduleRequest request, String username) {
        Project project = projectRepository.findById(request.getProjectId())
                .orElseThrow(() -> new ResourceNotFoundException("Proyecto no encontrado"));
        QaModule module = resolveModule(request.getModuleId(), project);
        User assignedTo = resolveAssignee(request.getAssignedToId());
        validateRecurrence(request);
        User createdBy = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        ExecutionSchedule schedule = ExecutionSchedule.builder()
                .project(project).module(module).assignedTo(assignedTo)
                .title(request.getTitle()).notes(request.getNotes())
                .recurrenceType(request.getRecurrenceType())
                .weekdays(request.getWeekdays() != null ? request.getWeekdays() : Set.of())
                .dayOfMonth(request.getDayOfMonth())
                .intervalDays(request.getIntervalDays())
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .createdBy(createdBy)
                .build();

        schedule = scheduleRepository.save(schedule);
        materializer.extendWindow(schedule);
        return toView(schedule);
    }

    @Override
    public ScheduleView updateSchedule(Long id, ScheduleRequest request) {
        ExecutionSchedule schedule = findOrThrow(id);
        Project project = projectRepository.findById(request.getProjectId())
                .orElseThrow(() -> new ResourceNotFoundException("Proyecto no encontrado"));
        QaModule module = resolveModule(request.getModuleId(), project);
        User assignedTo = resolveAssignee(request.getAssignedToId());
        validateRecurrence(request);

        schedule.setProject(project);
        schedule.setModule(module);
        schedule.setAssignedTo(assignedTo);
        schedule.setTitle(request.getTitle());
        schedule.setNotes(request.getNotes());
        schedule.setRecurrenceType(request.getRecurrenceType());
        schedule.setWeekdays(request.getWeekdays() != null ? request.getWeekdays() : Set.of());
        schedule.setDayOfMonth(request.getDayOfMonth());
        schedule.setIntervalDays(request.getIntervalDays());
        schedule.setStartDate(request.getStartDate());
        schedule.setEndDate(request.getEndDate());

        schedule = scheduleRepository.save(schedule);
        // Si está pausado no se regenera: setActive(true) es lo que la reactiva.
        if (schedule.isActive()) materializer.regenerateFuture(schedule);
        return toView(schedule);
    }

    @Override
    public ScheduleView setActive(Long id, boolean active) {
        ExecutionSchedule schedule = findOrThrow(id);
        schedule.setActive(active);
        schedule = scheduleRepository.save(schedule);

        if (active) {
            materializer.extendWindow(schedule);
        } else {
            // No se borran: quedan como historial de que se programaron y se pausaron.
            List<ExecutionOccurrence> futuras = occurrenceRepository
                    .findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED);
            futuras.forEach(o -> o.setStatus(OccurrenceStatus.CANCELLED));
            occurrenceRepository.saveAll(futuras);
        }
        return toView(schedule);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleView> listSchedules(Long projectId, Long assignedToId) {
        return scheduleRepository.findAll().stream()
                .filter(s -> projectId == null || s.getProject().getId().equals(projectId))
                .filter(s -> assignedToId == null || s.getAssignedTo().getId().equals(assignedToId))
                .sorted(Comparator.comparing(ExecutionSchedule::getCreatedAt).reversed())
                .map(this::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OccurrenceView> listOccurrences(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) throw new BadRequestException("La fecha final no puede ser anterior a la inicial");
        return occurrenceRepository.findByDueDateBetweenOrderByDueDateAsc(from, to).stream()
                .map(this::toOccurrenceView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RunProjectRef> listProjects() {
        return projectRepository.findAll().stream()
                .filter(Project::isActive)
                .sorted(Comparator.comparing(Project::getName))
                .map(p -> RunProjectRef.builder().id(p.getId()).name(p.getName()).repoUrl(p.getRepoUrl()).build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AssignableUserView> listAssignableUsers() {
        return userRepository.findByActiveTrueAndRoleIn(List.of(UserRole.QA_LEAD, UserRole.QA_ANALYST)).stream()
                .sorted(Comparator.comparing(User::getFullName))
                .map(u -> AssignableUserView.builder().id(u.getId()).username(u.getUsername()).fullName(u.getFullName()).build())
                .toList();
    }

    private ExecutionSchedule findOrThrow(Long id) {
        return scheduleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Programación no encontrada: " + id));
    }

    private QaModule resolveModule(Long moduleId, Project project) {
        if (moduleId == null) return null;
        QaModule module = moduleRepository.findById(moduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Módulo no encontrado"));
        if (module.getProject() == null || !module.getProject().getId().equals(project.getId()))
            throw new BadRequestException("El módulo no pertenece al proyecto seleccionado");
        return module;
    }

    private User resolveAssignee(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario asignado no encontrado"));
        if (!user.isActive()) throw new BadRequestException("El usuario asignado está inactivo");
        return user;
    }

    private void validateRecurrence(ScheduleRequest request) {
        switch (request.getRecurrenceType()) {
            case WEEKLY -> {
                if (request.getWeekdays() == null || request.getWeekdays().isEmpty())
                    throw new BadRequestException("Elegí al menos un día de la semana");
            }
            case MONTHLY -> {
                if (request.getDayOfMonth() == null)
                    throw new BadRequestException("Indicá el día del mes");
            }
            case CUSTOM_INTERVAL -> {
                if (request.getIntervalDays() == null || request.getIntervalDays() < 1)
                    throw new BadRequestException("Indicá cada cuántos días se repite");
            }
            case ONCE -> { /* sin campos adicionales */ }
        }
        if (request.getEndDate() != null && request.getEndDate().isBefore(request.getStartDate()))
            throw new BadRequestException("La fecha de fin no puede ser anterior al inicio");
    }

    private ScheduleView toView(ExecutionSchedule s) {
        return ScheduleView.builder()
                .id(s.getId())
                .projectId(s.getProject().getId()).projectName(s.getProject().getName())
                .moduleId(s.getModule() != null ? s.getModule().getId() : null)
                .moduleName(s.getModule() != null ? s.getModule().getName() : null)
                .assignedToId(s.getAssignedTo().getId()).assignedToName(s.getAssignedTo().getFullName())
                .title(s.getTitle()).notes(s.getNotes())
                .recurrenceType(s.getRecurrenceType()).weekdays(s.getWeekdays())
                .dayOfMonth(s.getDayOfMonth()).intervalDays(s.getIntervalDays())
                .startDate(s.getStartDate()).endDate(s.getEndDate())
                .active(s.isActive())
                .createdByName(s.getCreatedBy() != null ? s.getCreatedBy().getFullName() : null)
                .createdAt(s.getCreatedAt())
                .build();
    }

    private OccurrenceView toOccurrenceView(ExecutionOccurrence o) {
        return OccurrenceView.builder()
                .id(o.getId()).dueDate(o.getDueDate())
                .scheduleId(o.getSchedule().getId()).title(o.getSchedule().getTitle())
                .projectId(o.getProject().getId()).projectName(o.getProject().getName())
                .moduleId(o.getModule() != null ? o.getModule().getId() : null)
                .moduleName(o.getModule() != null ? o.getModule().getName() : null)
                .assignedToId(o.getAssignedTo().getId()).assignedToName(o.getAssignedTo().getFullName())
                .status(o.getStatus())
                .fulfilledByRunId(o.getFulfilledByRun() != null ? o.getFulfilledByRun().getId() : null)
                .fulfilledAt(o.getFulfilledAt())
                .build();
    }
}
```

- [ ] **Step 3: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.ScheduleRequest;
import com.royalnet.qareports.dto.Dtos.ScheduleView;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class ExecutionScheduleServiceTest {

    @Autowired private ExecutionScheduleService service;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrences;
    @Autowired private ProjectRepository projects;
    @Autowired private UserRepository users;

    private Long proyectoId;
    private Long asignadoId;

    private ScheduleRequest.ScheduleRequestBuilder base() {
        Project p = projects.save(Project.builder().name("Proyecto").repoUrl("https://git/svc-" + System.nanoTime()).build());
        User u = users.save(User.builder().username("qa-" + System.nanoTime()).email(System.nanoTime() + "@royalnet.com")
                .password("hash").fullName("QA Asignado").role(UserRole.QA_ANALYST).active(true).build());
        proyectoId = p.getId();
        asignadoId = u.getId();
        return ScheduleRequest.builder().projectId(proyectoId).assignedToId(asignadoId)
                .title("Regresión semanal").startDate(LocalDate.now());
    }

    @Test
    void crearUnaProgramacionSemanalGeneraOcurrenciasFuturas() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of(DayOfWeek.MONDAY)).build();

        ScheduleView vista = service.createSchedule(req, "admin");
        ExecutionSchedule schedule = scheduleRepository.findById(vista.getId()).orElseThrow();

        List<ExecutionOccurrence> generadas = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(
                schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED);

        assertThat(generadas).isNotEmpty();
        assertThat(generadas).allMatch(o -> o.getDueDate().getDayOfWeek() == DayOfWeek.MONDAY);
    }

    @Test
    void semanalSinDiasElegidosEsRechazada() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of()).build();

        assertThatThrownBy(() -> service.createSchedule(req, "admin")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void mensualSinDiaDelMesEsRechazada() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.MONTHLY).build();

        assertThatThrownBy(() -> service.createSchedule(req, "admin")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void pausarUnaProgramacionCancelaSusOcurrenciasFuturasSinBorrarlas() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of(DayOfWeek.MONDAY)).build();
        ScheduleView vista = service.createSchedule(req, "admin");
        ExecutionSchedule schedule = scheduleRepository.findById(vista.getId()).orElseThrow();

        int antes = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED).size();
        assertThat(antes).isGreaterThan(0);

        ScheduleView actualizada = service.setActive(vista.getId(), false);

        assertThat(actualizada.isActive()).isFalse();
        assertThat(occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED)).isEmpty();
        assertThat(occurrences.findByScheduleOrderByDueDateDesc(schedule)).isNotEmpty();
    }
}
```

- [ ] **Step 4: Run the tests**

Run: `mvn test -Dtest=ExecutionScheduleServiceTest` (from `ReportRas_Backe/`)
Expected: 4 tests PASS.

- [ ] **Step 5: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/service/ExecutionScheduleService.java \
        src/main/java/com/royalnet/qareports/service/impl/ExecutionScheduleServiceImpl.java \
        src/test/java/com/royalnet/qareports/service/ExecutionScheduleServiceTest.java
git commit -m "feat: add ExecutionScheduleService with validation and occurrence generation"
```

---

## Task 8: `ExecutionMatchingService` + hook into `IngestService`

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/ExecutionMatchingService.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/ExecutionMatchingServiceImpl.java`
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/IngestService.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/service/ExecutionMatchingServiceTest.java`

**Interfaces:**
- Consumes: `ExecutionOccurrenceRepository` (Task 2), `TestRun` (existing entity), `ExecutionScheduleService.createSchedule` (Task 7, used only in the test).
- Produces: `ExecutionMatchingService.tryFulfill(TestRun): void`. Called from `IngestService.ingestRun`.

- [ ] **Step 1: Create the interface**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/ExecutionMatchingService.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.TestRun;

public interface ExecutionMatchingService {
    void tryFulfill(TestRun run);
}
```

- [ ] **Step 2: Implement it**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/ExecutionMatchingServiceImpl.java`:
```java
package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.service.ExecutionMatchingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Cierra la ocurrencia programada más antigua pendiente para el usuario+proyecto
 * de una corrida real. No usa el módulo del schedule para decidir el match:
 * TestRun no tiene un módulo único (ver spec, sección "Decisiones tomadas").
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ExecutionMatchingServiceImpl implements ExecutionMatchingService {

    private final ExecutionOccurrenceRepository occurrenceRepository;

    @Override
    public void tryFulfill(TestRun run) {
        if (run.getUser() == null) return;

        List<ExecutionOccurrence> pendientes = occurrenceRepository.findByAssignedToAndProjectAndStatusInOrderByDueDateAsc(
                run.getUser(), run.getProject(), List.of(OccurrenceStatus.SCHEDULED, OccurrenceStatus.OVERDUE));
        if (pendientes.isEmpty()) return;

        ExecutionOccurrence occurrencia = pendientes.get(0);
        LocalDate fechaCorrida = (run.getReceivedAt() != null ? run.getReceivedAt() : LocalDateTime.now()).toLocalDate();

        occurrencia.setFulfilledByRun(run);
        occurrencia.setFulfilledAt(LocalDateTime.now());
        occurrencia.setStatus(fechaCorrida.isAfter(occurrencia.getDueDate()) ? OccurrenceStatus.LATE : OccurrenceStatus.ON_TIME);
        occurrenceRepository.save(occurrencia);
    }
}
```

- [ ] **Step 3: Hook it into `IngestService`**

In `IngestService.java`, add the import and the field:
```java
import com.royalnet.qareports.service.ExecutionMatchingService;
```
```java
    private final ExecutionMatchingService executionMatchingService;
```
Then in `ingestRun`, right after the `TestRun run = runRepository.save(...)` call, add:
```java
        TestRun run = runRepository.save(TestRun.builder()
                .runId(req.getRunId())
                .project(project)
                .user(user)
                .startedAt(req.getStartedAt())
                .finishedAt(req.getFinishedAt())
                .mode(req.getMode())
                .total(req.getTotal())
                .passed(req.getPassed())
                .failed(req.getFailed())
                .skipped(req.getSkipped())
                .durationMs(req.getDurationMs())
                .discardedByQa(req.isDiscardedByQa())
                .build());

        executionMatchingService.tryFulfill(run);

        Set<QaModule> modulosTocados = new HashSet<>();
```
(i.e. insert `executionMatchingService.tryFulfill(run);` between the `run = ...save(...)` statement and the pre-existing `Set<QaModule> modulosTocados = ...` line. Everything else in the method is unchanged.)

- [ ] **Step 4: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/service/ExecutionMatchingServiceTest.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.RunRequest;
import com.royalnet.qareports.dto.Dtos.ScheduleRequest;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class ExecutionMatchingServiceTest {

    @Autowired private ExecutionScheduleService scheduleService;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private IngestService ingestService;

    private User crearUsuario(String username) {
        return userRepository.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("QA " + username).role(UserRole.QA_ANALYST).active(true).build());
    }

    private RunRequest run(String repoUrl, String runId) {
        return RunRequest.builder().runId(runId).repoUrl(repoUrl).projectName("Proyecto")
                .mode("conjunto").total(1).passed(1).failed(0).skipped(0).durationMs(100L)
                .discardedByQa(false).tests(List.of()).build();
    }

    @Test
    void unaCorridaElMismoDiaQueVenceQuedaATiempo() {
        User pepito = crearUsuario("pepito-match1");
        Project proyecto = projectRepository.save(Project.builder().name("P").repoUrl("https://git/match1").build());

        scheduleService.createSchedule(ScheduleRequest.builder()
                .projectId(proyecto.getId()).assignedToId(pepito.getId()).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build(), "admin");

        ingestService.ingestRun(run("https://git/match1", "run-match-1"), "pepito-match1");

        ExecutionSchedule schedule = scheduleRepository.findAll().stream()
                .filter(s -> s.getAssignedTo().getId().equals(pepito.getId())).findFirst().orElseThrow();
        ExecutionOccurrence occurrencia = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule).get(0);

        assertThat(occurrencia.getStatus()).isEqualTo(OccurrenceStatus.ON_TIME);
        assertThat(occurrencia.getFulfilledByRun()).isNotNull();
    }

    @Test
    void unaCorridaSinUsuarioReconocidoNoEmparejaNada() {
        Project proyecto = projectRepository.save(Project.builder().name("P2").repoUrl("https://git/match2").build());
        User pepito = crearUsuario("pepito-match2");

        scheduleService.createSchedule(ScheduleRequest.builder()
                .projectId(proyecto.getId()).assignedToId(pepito.getId()).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build(), "admin");

        // "inexistente" no está en la base: IngestService guarda user=null en ese caso.
        ingestService.ingestRun(run("https://git/match2", "run-match-2"), "inexistente");

        ExecutionSchedule schedule = scheduleRepository.findAll().stream()
                .filter(s -> s.getAssignedTo().getId().equals(pepito.getId())).findFirst().orElseThrow();
        ExecutionOccurrence occurrencia = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule).get(0);

        assertThat(occurrencia.getStatus()).isEqualTo(OccurrenceStatus.SCHEDULED);
        assertThat(occurrencia.getFulfilledByRun()).isNull();
    }

    @Test
    void unaCorridaDespuesDelVencimientoQuedaAtrasada() {
        User pepito = crearUsuario("pepito-match3");
        Project proyecto = projectRepository.save(Project.builder().name("P3").repoUrl("https://git/match3").build());

        // Se crea directo la ocurrencia ya OVERDUE (como la dejaría el barrido
        // diario) en vez de pasar por el generador, para no depender de la fecha real.
        ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                .project(proyecto).assignedTo(pepito).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now().minusDays(1)).build());
        occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(LocalDate.now().minusDays(1))
                .project(proyecto).assignedTo(pepito).status(OccurrenceStatus.OVERDUE).build());

        ingestService.ingestRun(run("https://git/match3", "run-match-3"), "pepito-match3");

        ExecutionOccurrence occurrencia = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule).get(0);
        assertThat(occurrencia.getStatus()).isEqualTo(OccurrenceStatus.LATE);
    }
}
```

- [ ] **Step 5: Run the tests**

Run: `mvn test -Dtest=ExecutionMatchingServiceTest` (from `ReportRas_Backe/`)
Expected: 3 tests PASS. Also run `mvn test -Dtest=IngestRunTest` to confirm the existing ingest tests still pass unmodified.

- [ ] **Step 6: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/service/ExecutionMatchingService.java \
        src/main/java/com/royalnet/qareports/service/impl/ExecutionMatchingServiceImpl.java \
        src/main/java/com/royalnet/qareports/service/IngestService.java \
        src/test/java/com/royalnet/qareports/service/ExecutionMatchingServiceTest.java
git commit -m "feat: match incoming TestRuns to pending scheduled executions"
```

---

## Task 9: `NotificationService`

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/NotificationService.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/NotificationServiceImpl.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/service/NotificationServiceTest.java`

**Interfaces:**
- Consumes: `NotificationRepository`, `UserRepository` (Task 2), `NotificationView` (Task 3), `ExecutionOccurrence` (Task 1).
- Produces: `NotificationService` with `notifyDueToday(ExecutionOccurrence): void`, `notifyOverdue(ExecutionOccurrence): void`, `listMine(String username, boolean unreadOnly): List<NotificationView>`, `markRead(Long id, String username): void`, `markAllRead(String username): void`. `notifyDueToday`/`notifyOverdue` are called by Task 10 (`ExecutionSweepJob`); `listMine`/`markRead`/`markAllRead` are called by Task 11 (`NotificationController`).

- [ ] **Step 1: Create the interface**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/NotificationService.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.ExecutionOccurrence;

import java.util.List;

public interface NotificationService {
    void notifyDueToday(ExecutionOccurrence occurrence);
    void notifyOverdue(ExecutionOccurrence occurrence);
    List<NotificationView> listMine(String username, boolean unreadOnly);
    void markRead(Long id, String username);
    void markAllRead(String username);
}
```

- [ ] **Step 2: Implement it**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/impl/NotificationServiceImpl.java`:
```java
package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.Notification;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.NotificationType;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.NotificationRepository;
import com.royalnet.qareports.repository.UserRepository;
import com.royalnet.qareports.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    @Override
    public void notifyDueToday(ExecutionOccurrence occurrence) {
        crear(occurrence.getAssignedTo(), NotificationType.EXECUTION_DUE_TODAY,
                "Ejecución programada para hoy",
                "Te toca ejecutar \"" + occurrence.getSchedule().getTitle() + "\" en " + occurrence.getProject().getName() + ".",
                occurrence);
    }

    @Override
    public void notifyOverdue(ExecutionOccurrence occurrence) {
        String mensaje = "\"" + occurrence.getSchedule().getTitle() + "\" en " + occurrence.getProject().getName()
                + " venció el " + occurrence.getDueDate() + " y todavía no se ejecutó.";
        crear(occurrence.getAssignedTo(), NotificationType.EXECUTION_OVERDUE, "Ejecución atrasada", mensaje, occurrence);

        User creador = occurrence.getSchedule().getCreatedBy();
        if (creador != null && !creador.getId().equals(occurrence.getAssignedTo().getId())) {
            crear(creador, NotificationType.EXECUTION_OVERDUE, "Ejecución atrasada", mensaje, occurrence);
        }
    }

    private void crear(User destinatario, NotificationType tipo, String titulo, String mensaje, ExecutionOccurrence occurrence) {
        notificationRepository.save(Notification.builder()
                .recipient(destinatario).type(tipo).title(titulo).message(mensaje)
                .occurrence(occurrence).read(false).build());
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationView> listMine(String username, boolean unreadOnly) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));
        List<Notification> notificaciones = unreadOnly
                ? notificationRepository.findByRecipientAndReadFalseOrderByCreatedAtDesc(user)
                : notificationRepository.findByRecipientOrderByCreatedAtDesc(user);
        return notificaciones.stream().map(this::toView).toList();
    }

    @Override
    public void markRead(Long id, String username) {
        Notification n = notificationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notificación no encontrada"));
        if (!n.getRecipient().getUsername().equals(username))
            throw new ResourceNotFoundException("Notificación no encontrada");
        n.setRead(true);
        notificationRepository.save(n);
    }

    @Override
    public void markAllRead(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));
        List<Notification> pendientes = notificationRepository.findByRecipientAndReadFalseOrderByCreatedAtDesc(user);
        pendientes.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(pendientes);
    }

    private NotificationView toView(Notification n) {
        return NotificationView.builder()
                .id(n.getId()).type(n.getType()).title(n.getTitle()).message(n.getMessage())
                .occurrenceId(n.getOccurrence() != null ? n.getOccurrence().getId() : null)
                .read(n.isRead()).createdAt(n.getCreatedAt())
                .build();
    }
}
```

- [ ] **Step 3: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/service/NotificationServiceTest.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class NotificationServiceTest {

    @Autowired private NotificationService notificationService;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private UserRepository userRepository;

    private ExecutionOccurrence crearOcurrencia(User asignado, User creador) {
        Project p = projectRepository.save(Project.builder().name("P").repoUrl("https://git/notif-" + System.nanoTime()).build());
        ExecutionSchedule s = scheduleRepository.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).createdBy(creador).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
        return occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(s).dueDate(LocalDate.now()).project(p).assignedTo(asignado)
                .status(OccurrenceStatus.SCHEDULED).build());
    }

    private User crearUsuario(String username, UserRole rol) {
        return userRepository.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("Persona " + username).role(rol).active(true).build());
    }

    @Test
    void marcarLeidaSoloAfectaALasPropias() {
        User pepito = crearUsuario("pepito-n1", UserRole.QA_ANALYST);
        User otro = crearUsuario("otro-n1", UserRole.QA_ANALYST);

        ExecutionOccurrence occ = crearOcurrencia(pepito, pepito);
        notificationService.notifyDueToday(occ);

        assertThat(notificationService.listMine("otro-n1", false)).isEmpty();

        List<NotificationView> dePepito = notificationService.listMine("pepito-n1", false);
        assertThat(dePepito).hasSize(1);
        assertThat(dePepito.get(0).isRead()).isFalse();

        assertThatThrownBy(() -> notificationService.markRead(dePepito.get(0).getId(), "otro-n1"))
                .isInstanceOf(ResourceNotFoundException.class);

        notificationService.markRead(dePepito.get(0).getId(), "pepito-n1");
        assertThat(notificationService.listMine("pepito-n1", true)).isEmpty();
    }

    @Test
    void notifyOverdueAvisaAlAsignadoYAQuienCreoElSchedule() {
        User creador = crearUsuario("lider-n1", UserRole.QA_LEAD);
        User asignado = crearUsuario("qa-n1", UserRole.QA_ANALYST);

        ExecutionOccurrence occ = crearOcurrencia(asignado, creador);
        occ.setStatus(OccurrenceStatus.OVERDUE);
        occurrenceRepository.save(occ);

        notificationService.notifyOverdue(occ);

        assertThat(notificationService.listMine("qa-n1", false)).hasSize(1);
        assertThat(notificationService.listMine("lider-n1", false)).hasSize(1);
    }

    @Test
    void notifyOverdueNoDuplicaCuandoElCreadorEsElMismoAsignado() {
        User pepito = crearUsuario("pepito-n2", UserRole.QA_ANALYST);

        ExecutionOccurrence occ = crearOcurrencia(pepito, pepito);
        notificationService.notifyOverdue(occ);

        assertThat(notificationService.listMine("pepito-n2", false)).hasSize(1);
    }
}
```

- [ ] **Step 4: Run the tests**

Run: `mvn test -Dtest=NotificationServiceTest` (from `ReportRas_Backe/`)
Expected: 3 tests PASS.

- [ ] **Step 5: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/service/NotificationService.java \
        src/main/java/com/royalnet/qareports/service/impl/NotificationServiceImpl.java \
        src/test/java/com/royalnet/qareports/service/NotificationServiceTest.java
git commit -m "feat: add NotificationService"
```

---

## Task 10: `ExecutionSweepJob` (daily scheduled sweep)

**Files:**
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/QaReportsApplication.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/service/ExecutionSweepJob.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/service/ExecutionSweepJobTest.java`

**Interfaces:**
- Consumes: `ExecutionScheduleRepository`, `ExecutionOccurrenceRepository` (Task 2), `OccurrenceMaterializer` (Task 6), `NotificationService` (Task 9).
- Produces: `ExecutionSweepJob.run(): void` — a public, directly-callable method (not just the `@Scheduled` wrapper) so tests can invoke it without waiting for the cron trigger.

- [ ] **Step 1: Enable scheduling on the application class**

In `QaReportsApplication.java`, add the import and annotation:
```java
package com.royalnet.qareports;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class QaReportsApplication {
    public static void main(String[] args) {
        SpringApplication.run(QaReportsApplication.class, args);
    }
}
```

- [ ] **Step 2: Implement the job**

`ReportRas_Backe/src/main/java/com/royalnet/qareports/service/ExecutionSweepJob.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Barrido diario: extiende la ventana de ocurrencias, marca como atrasadas las
 * que vencieron sin ejecutarse, y recuerda las que vencen hoy. Corre a las
 * 00:05 hora Colombia — después de medianoche, para que "ayer" ya haya cerrado.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ExecutionSweepJob {

    private final ExecutionScheduleRepository scheduleRepository;
    private final ExecutionOccurrenceRepository occurrenceRepository;
    private final OccurrenceMaterializer materializer;
    private final NotificationService notificationService;

    @Scheduled(cron = "0 5 0 * * *", zone = "America/Bogota")
    @Transactional
    public void run() {
        LocalDate hoy = LocalDate.now();

        for (ExecutionSchedule schedule : scheduleRepository.findByActiveTrue()) {
            materializer.extendWindow(schedule);
        }

        List<ExecutionOccurrence> atrasadas = occurrenceRepository.findByDueDateBeforeAndStatus(hoy, OccurrenceStatus.SCHEDULED);
        for (ExecutionOccurrence occ : atrasadas) {
            occ.setStatus(OccurrenceStatus.OVERDUE);
            occ.setNotifiedOverdueAt(LocalDateTime.now());
            occurrenceRepository.save(occ);
            notificationService.notifyOverdue(occ);
        }
        log.info("Barrido de ejecuciones: {} pasaron a atrasadas", atrasadas.size());

        List<ExecutionOccurrence> hoyPendientes = occurrenceRepository.findByDueDateAndStatus(hoy, OccurrenceStatus.SCHEDULED);
        int recordatoriosEnviados = 0;
        for (ExecutionOccurrence occ : hoyPendientes) {
            if (occ.getNotifiedDueAt() != null) continue;
            occ.setNotifiedDueAt(LocalDateTime.now());
            occurrenceRepository.save(occ);
            notificationService.notifyDueToday(occ);
            recordatoriosEnviados++;
        }
        log.info("Barrido de ejecuciones: {} recordatorios de hoy enviados", recordatoriosEnviados);
    }
}
```

- [ ] **Step 3: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/service/ExecutionSweepJobTest.java`:
```java
package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class ExecutionSweepJobTest {

    @Autowired private ExecutionSweepJob job;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private UserRepository userRepository;

    private User usuario(String username) {
        return userRepository.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("QA").role(UserRole.QA_ANALYST).active(true).build());
    }

    @Test
    void unaOcurrenciaVencidaPasaAAtrasadaYGeneraUnaNotificacion() {
        User asignado = usuario("sweep1");
        Project p = projectRepository.save(Project.builder().name("P").repoUrl("https://git/sweep1").build());
        ExecutionSchedule s = scheduleRepository.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now().minusDays(2)).build());
        ExecutionOccurrence occ = occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(s).dueDate(LocalDate.now().minusDays(2)).project(p).assignedTo(asignado)
                .status(OccurrenceStatus.SCHEDULED).build());

        job.run();

        ExecutionOccurrence actualizada = occurrenceRepository.findById(occ.getId()).orElseThrow();
        assertThat(actualizada.getStatus()).isEqualTo(OccurrenceStatus.OVERDUE);
        assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado)).isNotEmpty();
    }

    @Test
    void unaOcurrenciaQueVenceHoyRecibeUnSoloRecordatorioAunqueElJobCorraDosVeces() {
        User asignado = usuario("sweep2");
        Project p = projectRepository.save(Project.builder().name("P2").repoUrl("https://git/sweep2").build());
        ExecutionSchedule s = scheduleRepository.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
        occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(s).dueDate(LocalDate.now()).project(p).assignedTo(asignado)
                .status(OccurrenceStatus.SCHEDULED).build());

        job.run();
        job.run();

        assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado)).hasSize(1);
    }
}
```

- [ ] **Step 4: Run the tests**

Run: `mvn test -Dtest=ExecutionSweepJobTest` (from `ReportRas_Backe/`)
Expected: 2 tests PASS. Also run `mvn test -Dtest=ContextLoadsTest` to confirm `@EnableScheduling` doesn't break context startup.

- [ ] **Step 5: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/QaReportsApplication.java \
        src/main/java/com/royalnet/qareports/service/ExecutionSweepJob.java \
        src/test/java/com/royalnet/qareports/service/ExecutionSweepJobTest.java
git commit -m "feat: add daily sweep job for overdue/due-today executions"
```

---

## Task 11: Controllers (`ExecutionController`, `NotificationController`)

**Files:**
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/controller/ExecutionController.java`
- Create: `ReportRas_Backe/src/main/java/com/royalnet/qareports/controller/NotificationController.java`

**Interfaces:**
- Consumes: `ExecutionScheduleService` (Task 7), `NotificationService` (Task 9), `SetActiveRequest` (existing DTO, reused).
- Produces: HTTP endpoints consumed by Task 12 (security tests) and the frontend (Tasks 15-19).

- [ ] **Step 1: Create `ExecutionController`**

```java
package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.service.ExecutionScheduleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/executions")
@RequiredArgsConstructor
public class ExecutionController {

    private final ExecutionScheduleService scheduleService;

    // GET /api/executions?projectId=1&assignedToId=2
    @GetMapping
    public ResponseEntity<ApiResponse<List<ScheduleView>>> listar(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long assignedToId) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listSchedules(projectId, assignedToId)));
    }

    // GET /api/executions/occurrences?from=2026-08-01&to=2026-08-31 — datos del calendario
    @GetMapping("/occurrences")
    public ResponseEntity<ApiResponse<List<OccurrenceView>>> listarOcurrencias(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listOccurrences(from, to)));
    }

    // GET /api/executions/projects — para el select de proyectos del formulario
    @GetMapping("/projects")
    public ResponseEntity<ApiResponse<List<RunProjectRef>>> listarProyectos() {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listProjects()));
    }

    // GET /api/executions/assignable-users — para el select de asignado
    @GetMapping("/assignable-users")
    public ResponseEntity<ApiResponse<List<AssignableUserView>>> listarAsignables() {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listAssignableUsers()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ScheduleView>> crear(
            @Valid @RequestBody ScheduleRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Ejecución programada",
                scheduleService.createSchedule(request, userDetails.getUsername())));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ScheduleView>> actualizar(
            @PathVariable Long id, @Valid @RequestBody ScheduleRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Programación actualizada",
                scheduleService.updateSchedule(id, request)));
    }

    // PATCH /api/executions/{id}/active — pausar (active:false) o reanudar (active:true).
    // No hay DELETE: ver Global Constraints del plan.
    @PatchMapping("/{id}/active")
    public ResponseEntity<ApiResponse<ScheduleView>> cambiarActivo(
            @PathVariable Long id, @Valid @RequestBody SetActiveRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                request.getActive() ? "Programación reanudada" : "Programación pausada",
                scheduleService.setActive(id, request.getActive())));
    }
}
```

- [ ] **Step 2: Create `NotificationController`**

```java
package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.ApiResponse;
import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationView>>> listar(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.listMine(auth.getName(), unreadOnly)));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<Void>> marcarLeida(@PathVariable Long id, Authentication auth) {
        notificationService.markRead(id, auth.getName());
        return ResponseEntity.ok(ApiResponse.ok("Notificación marcada como leída", null));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> marcarTodasLeidas(Authentication auth) {
        notificationService.markAllRead(auth.getName());
        return ResponseEntity.ok(ApiResponse.ok("Notificaciones marcadas como leídas", null));
    }
}
```

- [ ] **Step 3: Compile to verify**

Run: `mvn compile` (from `ReportRas_Backe/`)
Expected: BUILD SUCCESS. (These endpoints aren't secured yet — Task 12 does that. Don't skip Task 12; without it every route here defaults to `authenticated()` via the existing `.anyRequest().authenticated()` catch-all, which is wrong for the `POST`/`PUT`/`PATCH` schedule-management routes that must be `QA_LEAD`-only.)

- [ ] **Step 4: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/controller/ExecutionController.java \
        src/main/java/com/royalnet/qareports/controller/NotificationController.java
git commit -m "feat: add ExecutionController and NotificationController"
```

---

## Task 12: Security rules + tests

**Files:**
- Modify: `ReportRas_Backe/src/main/java/com/royalnet/qareports/config/SecurityConfig.java`
- Test: `ReportRas_Backe/src/test/java/com/royalnet/qareports/security/ExecutionSecurityTest.java`

**Interfaces:**
- Consumes: endpoints from Task 11.
- Produces: enforced access rules — `GET /api/executions/**` and `/api/notifications/**` open to any authenticated user; `POST`/`PUT`/`PATCH /api/executions/**` (schedule management) restricted to `QA_LEAD` (which `INFRA` also satisfies via role inheritance).

- [ ] **Step 1: Add the matchers**

In `SecurityConfig.java`, inside `authorizeHttpRequests`, add these lines right before `.anyRequest().authenticated()`:
```java
                // Ejecuciones programadas: todos ven el calendario, solo QA_LEAD programa.
                .requestMatchers(HttpMethod.GET, "/api/executions/**").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/executions").hasRole("QA_LEAD")
                .requestMatchers(HttpMethod.PUT, "/api/executions/**").hasRole("QA_LEAD")
                .requestMatchers(HttpMethod.PATCH, "/api/executions/**").hasRole("QA_LEAD")
                // Notificaciones: cada quien administra las suyas.
                .requestMatchers("/api/notifications/**").authenticated()
                .anyRequest().authenticated()
```
(Replace the existing final `.anyRequest().authenticated()` line with the block above — i.e. insert the six new lines directly above it, keeping `.anyRequest().authenticated()` as the last line in the chain.)

- [ ] **Step 2: Write the test**

`ReportRas_Backe/src/test/java/com/royalnet/qareports/security/ExecutionSecurityTest.java`:
```java
package com.royalnet.qareports.security;

import com.royalnet.qareports.TestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class ExecutionSecurityTest {

    @Autowired private MockMvc mvc;

    @Test
    void verElCalendarioAnonimoQuedaRechazado() throws Exception {
        mvc.perform(get("/api/executions/occurrences?from=2026-08-01&to=2026-08-31"))
           .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST", "VIEWER"})
    void unAnalistaPuedeVerPeroNoProgramar() throws Exception {
        mvc.perform(get("/api/executions/occurrences?from=2026-08-01&to=2026-08-31"))
           .andExpect(status().isOk());
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD", "QA_ANALYST", "VIEWER"})
    void unLiderPuedeProgramar() throws Exception {
        // Cuerpo inválido a propósito: lo que se verifica es que atraviesa la
        // autorización (400 de validación, no 403).
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "infra", roles = {"INFRA", "QA_LEAD", "QA_ANALYST", "VIEWER"})
    void infraTambienPuedeProgramar() throws Exception {
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST", "VIEWER"})
    void cadaQuienAdministraSusPropiasNotificaciones() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isOk());
    }

    @Test
    void lasNotificacionesAnonimasQuedanRechazadas() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
    }
}
```

- [ ] **Step 3: Run the tests**

Run: `mvn test -Dtest=ExecutionSecurityTest` (from `ReportRas_Backe/`)
Expected: 6 tests PASS. Also run `mvn test -Dtest=SecurityRulesTest` to confirm the pre-existing security rules are untouched.

- [ ] **Step 4: Run the full backend suite**

Run: `mvn test` (from `ReportRas_Backe/`)
Expected: BUILD SUCCESS, all tests pass (existing + new).

- [ ] **Step 5: Commit**

```bash
cd ReportRas_Backe
git add src/main/java/com/royalnet/qareports/config/SecurityConfig.java \
        src/test/java/com/royalnet/qareports/security/ExecutionSecurityTest.java
git commit -m "feat: secure execution and notification endpoints"
```

---

## Task 13: Migration doc (documentation only)

**Files:**
- Create: `ReportRas_Backe/migrations/2026-08-03-modulo-ejecucion.sql`

**Interfaces:** none — this file is not executed by the app (schema is Hibernate `ddl-auto: update`, per existing convention documented in the `2026-08-03-rol-infra.sql` migration file already in the repo).

- [ ] **Step 1: Write the file**

```sql
-- Documentación de las tablas del módulo Ejecución (calendario + notificaciones).
-- Las crea Hibernate vía ddl-auto: update; este archivo no se ejecuta, es solo
-- el registro de qué se agregó (misma convención que el resto de migrations/).

CREATE TABLE execution_schedules (
    id               BIGSERIAL PRIMARY KEY,
    project_id       BIGINT NOT NULL REFERENCES projects(id),
    module_id        BIGINT REFERENCES qa_modules(id),
    assigned_to      BIGINT NOT NULL REFERENCES users(id),
    title            VARCHAR(150) NOT NULL,
    notes            VARCHAR(500),
    recurrence_type  VARCHAR(30) NOT NULL,
    day_of_month     INT,
    interval_days    INT,
    start_date       DATE NOT NULL,
    end_date         DATE,
    active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_by       BIGINT REFERENCES users(id),
    created_at       TIMESTAMP,
    updated_at       TIMESTAMP
);

CREATE TABLE execution_schedule_weekdays (
    schedule_id BIGINT NOT NULL REFERENCES execution_schedules(id),
    weekday     VARCHAR(15) NOT NULL
);

CREATE TABLE execution_occurrences (
    id                  BIGSERIAL PRIMARY KEY,
    schedule_id         BIGINT NOT NULL REFERENCES execution_schedules(id),
    due_date            DATE NOT NULL,
    project_id          BIGINT NOT NULL REFERENCES projects(id),
    module_id           BIGINT REFERENCES qa_modules(id),
    assigned_to         BIGINT NOT NULL REFERENCES users(id),
    status              VARCHAR(20) NOT NULL,
    fulfilled_by_run_id BIGINT REFERENCES test_runs(id),
    fulfilled_at        TIMESTAMP,
    notified_due_at     TIMESTAMP,
    notified_overdue_at TIMESTAMP,
    CONSTRAINT uk_occurrence_schedule_date UNIQUE (schedule_id, due_date)
);

CREATE TABLE notifications (
    id            BIGSERIAL PRIMARY KEY,
    recipient_id  BIGINT NOT NULL REFERENCES users(id),
    type          VARCHAR(30) NOT NULL,
    title         VARCHAR(150) NOT NULL,
    message       VARCHAR(500) NOT NULL,
    occurrence_id BIGINT REFERENCES execution_occurrences(id),
    read          BOOLEAN NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMP
);
```

- [ ] **Step 2: Commit**

```bash
cd ReportRas_Backe
git add migrations/2026-08-03-modulo-ejecucion.sql
git commit -m "docs: document the execution module's schema"
```

---

## Task 14: Frontend — `puedeProgramarEjecuciones` role check

**Files:**
- Modify: `Frontend_RasiReport/src/auth/access.js`
- Modify: `Frontend_RasiReport/src/auth/access.test.js`

**Interfaces:**
- Produces: `puedeProgramarEjecuciones(role: string): boolean`. Used by Task 19 (`ExecutionTab.jsx`), Task 18 (`DayPanel.jsx`), Task 20 (`Sidebar.jsx` — visibility of the create controls, not the tab itself, which is visible to everyone).

- [ ] **Step 1: Add the function**

In `access.js`, add below `puedeGestionarUsuarios`:
```js
// Igual que la gestión de usuarios: INFRA hereda los permisos de QA_LEAD en el
// backend, pero el frontend compara el rol crudo de la sesión, no la jerarquía
// expandida — por eso se listan los dos explícitamente.
export const puedeProgramarEjecuciones = (rol) => rol === 'INFRA' || rol === 'QA_LEAD';
```

- [ ] **Step 2: Add the test**

In `access.test.js`, add the import and a new `describe` block:
```js
import { puedeEntrarAlPanel, puedeGestionarUsuarios, puedeProgramarEjecuciones, etiquetaDeRol } from './access.js';
```
```js
describe('puedeProgramarEjecuciones', () => {
  it('infraestructura y el líder de QA pueden programar ejecuciones', () => {
    expect(puedeProgramarEjecuciones('INFRA')).toBe(true);
    expect(puedeProgramarEjecuciones('QA_LEAD')).toBe(true);
  });

  it('analista y consulta no pueden programar', () => {
    expect(puedeProgramarEjecuciones('QA_ANALYST')).toBe(false);
    expect(puedeProgramarEjecuciones('VIEWER')).toBe(false);
    expect(puedeProgramarEjecuciones(undefined)).toBe(false);
  });
});
```

- [ ] **Step 3: Run the test**

Run: `npx vitest run src/auth/access.test.js` (from `Frontend_RasiReport/`)
Expected: all tests in the file PASS (existing + 2 new).

- [ ] **Step 4: Commit**

```bash
cd Frontend_RasiReport
git add src/auth/access.js src/auth/access.test.js
git commit -m "feat: add puedeProgramarEjecuciones role check"
```

---

## Task 15: Frontend — API clients

**Files:**
- Create: `Frontend_RasiReport/src/api/executions.js`
- Create: `Frontend_RasiReport/src/api/notifications.js`

**Interfaces:**
- Consumes: `apiFetch` from `src/api/client.js` (existing), endpoints from Task 11.
- Produces: `listOccurrences(from, to)`, `listSchedules({projectId, assignedToId})`, `createSchedule(payload)`, `updateSchedule(id, payload)`, `setScheduleActive(id, active)`, `listProjects()`, `listAssignableUsers()`, `listModuleOptions(projectId)`, `listNotifications({unreadOnly})`, `markNotificationRead(id)`, `markAllNotificationsRead()`. Used by Tasks 17-19.

- [ ] **Step 1: Create `api/executions.js`**

```js
import { apiFetch } from './client.js';

export function listOccurrences(from, to) {
  return apiFetch(`/api/executions/occurrences?from=${from}&to=${to}`);
}

export function listSchedules({ projectId, assignedToId } = {}) {
  const params = new URLSearchParams();
  if (projectId != null) params.set('projectId', String(projectId));
  if (assignedToId != null) params.set('assignedToId', String(assignedToId));
  const qs = params.toString();
  return apiFetch(`/api/executions${qs ? `?${qs}` : ''}`);
}

export function createSchedule(payload) {
  return apiFetch('/api/executions', { method: 'POST', body: JSON.stringify(payload) });
}

export function updateSchedule(id, payload) {
  return apiFetch(`/api/executions/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
}

export function setScheduleActive(id, active) {
  return apiFetch(`/api/executions/${id}/active`, { method: 'PATCH', body: JSON.stringify({ active }) });
}

export function listProjects() {
  return apiFetch('/api/executions/projects');
}

export function listAssignableUsers() {
  return apiFetch('/api/executions/assignable-users');
}

export function listModuleOptions(projectId) {
  return apiFetch(`/api/modules/by-project/${projectId}`);
}
```

- [ ] **Step 2: Create `api/notifications.js`**

```js
import { apiFetch } from './client.js';

export function listNotifications({ unreadOnly = false } = {}) {
  return apiFetch(`/api/notifications?unreadOnly=${unreadOnly}`);
}

export function markNotificationRead(id) {
  return apiFetch(`/api/notifications/${id}/read`, { method: 'PATCH' });
}

export function markAllNotificationsRead() {
  return apiFetch('/api/notifications/read-all', { method: 'PATCH' });
}
```

- [ ] **Step 3: Verify the app still builds**

Run: `npm run build` (from `Frontend_RasiReport/`)
Expected: build succeeds (these files aren't imported anywhere yet, so this just proves no syntax errors).

- [ ] **Step 4: Commit**

```bash
cd Frontend_RasiReport
git add src/api/executions.js src/api/notifications.js
git commit -m "feat: add API clients for executions and notifications"
```

---

## Task 16: Frontend — `calendarMath.js` (pure date-grid logic)

**Files:**
- Create: `Frontend_RasiReport/src/screens/execution/calendarMath.js`
- Create: `Frontend_RasiReport/src/screens/execution/calendarMath.test.js`

**Interfaces:**
- Produces: `toISODate(date: Date): string`, `monthGrid(year, month): Array<Array<{date, iso, inMonth}>>` (array of full weeks, Sunday-first, covering the given month), `addMonths(year, month, delta): {year, month}`, `monthLabel(year, month): string`, `NOMBRES_DIA: string[]`. Used by Task 19 (`ExecutionTab.jsx`).

- [ ] **Step 1: Write the failing tests**

`Frontend_RasiReport/src/screens/execution/calendarMath.test.js`:
```js
import { describe, it, expect } from 'vitest';
import { toISODate, monthGrid, addMonths, monthLabel } from './calendarMath.js';

describe('toISODate', () => {
  it('formatea con ceros a la izquierda', () => {
    expect(toISODate(new Date(2026, 0, 5))).toBe('2026-01-05');
    expect(toISODate(new Date(2026, 7, 31))).toBe('2026-08-31');
  });
});

describe('monthGrid', () => {
  it('cada semana tiene 7 días y todas las semanas tienen la misma cantidad', () => {
    const semanas = monthGrid(2026, 7); // agosto 2026
    expect(semanas.every(s => s.length === 7)).toBe(true);
  });

  it('el primer día de la grilla es domingo y el último es sábado', () => {
    const semanas = monthGrid(2026, 7);
    expect(semanas[0][0].date.getDay()).toBe(0);
    expect(semanas.at(-1).at(-1).date.getDay()).toBe(6);
  });

  it('incluye todos los días del mes marcados inMonth=true', () => {
    const semanas = monthGrid(2026, 7); // agosto 2026 tiene 31 días
    const diasDelMes = semanas.flat().filter(d => d.inMonth);
    expect(diasDelMes).toHaveLength(31);
    expect(diasDelMes[0].date.getDate()).toBe(1);
    expect(diasDelMes.at(-1).date.getDate()).toBe(31);
  });

  it('los días de relleno de otro mes quedan marcados inMonth=false', () => {
    const semanas = monthGrid(2026, 7);
    const relleno = semanas.flat().filter(d => !d.inMonth);
    // Agosto 2026 empieza sábado y termina lunes: hay relleno en ambas puntas.
    expect(relleno.length).toBeGreaterThan(0);
  });
});

describe('addMonths', () => {
  it('avanza dentro del mismo año', () => {
    expect(addMonths(2026, 7, 1)).toEqual({ year: 2026, month: 8 });
  });

  it('diciembre + 1 pasa al año siguiente', () => {
    expect(addMonths(2026, 11, 1)).toEqual({ year: 2027, month: 0 });
  });

  it('enero - 1 retrocede al año anterior', () => {
    expect(addMonths(2026, 0, -1)).toEqual({ year: 2025, month: 11 });
  });
});

describe('monthLabel', () => {
  it('devuelve el nombre del mes en español y el año', () => {
    expect(monthLabel(2026, 7)).toBe('Agosto 2026');
  });
});
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `npx vitest run src/screens/execution/calendarMath.test.js` (from `Frontend_RasiReport/`)
Expected: fails — module `./calendarMath.js` doesn't exist yet.

- [ ] **Step 3: Implement `calendarMath.js`**

`Frontend_RasiReport/src/screens/execution/calendarMath.js`:
```js
const MESES = ['Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio', 'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre'];

export const NOMBRES_DIA = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb'];

export function toISODate(date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

/** Semanas completas (domingo a sábado) que cubren el mes dado. */
export function monthGrid(year, month) {
  const primerDia = new Date(year, month, 1);
  const ultimoDia = new Date(year, month + 1, 0);

  const inicio = new Date(primerDia);
  inicio.setDate(inicio.getDate() - inicio.getDay());

  const fin = new Date(ultimoDia);
  fin.setDate(fin.getDate() + (6 - fin.getDay()));

  const semanas = [];
  let cursor = new Date(inicio);
  while (cursor <= fin) {
    const semana = [];
    for (let i = 0; i < 7; i++) {
      semana.push({ date: new Date(cursor), iso: toISODate(cursor), inMonth: cursor.getMonth() === month });
      cursor.setDate(cursor.getDate() + 1);
    }
    semanas.push(semana);
  }
  return semanas;
}

export function addMonths(year, month, delta) {
  const d = new Date(year, month + delta, 1);
  return { year: d.getFullYear(), month: d.getMonth() };
}

export function monthLabel(year, month) {
  return `${MESES[month]} ${year}`;
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `npx vitest run src/screens/execution/calendarMath.test.js` (from `Frontend_RasiReport/`)
Expected: all tests PASS.

- [ ] **Step 5: Commit**

```bash
cd Frontend_RasiReport
git add src/screens/execution/calendarMath.js src/screens/execution/calendarMath.test.js
git commit -m "feat: add pure calendar date-grid math"
```

---

## Task 17: Frontend — `NotificationBell` + `TopBar` wiring

**Files:**
- Create: `Frontend_RasiReport/src/components/NotificationBell.jsx`
- Modify: `Frontend_RasiReport/src/components/TopBar.jsx`

**Interfaces:**
- Consumes: `listNotifications`, `markNotificationRead`, `markAllNotificationsRead` (Task 15), `ICONS.bell` (existing, `Icon.jsx`), `C`/`FONT` (existing, `theme.js`).
- Produces: `<NotificationBell />` — self-contained, rendered inside `TopBar`.

- [ ] **Step 1: Create `NotificationBell.jsx`**

```jsx
import { useEffect, useRef, useState } from 'react';
import { Ic, ICONS } from './Icon.jsx';
import { C, FONT } from '../theme.js';
import { listNotifications, markNotificationRead, markAllNotificationsRead } from '../api/notifications.js';

const POLL_MS = 60000;

export default function NotificationBell() {
  const [abierto, setAbierto] = useState(false);
  const [notificaciones, setNotificaciones] = useState([]);
  const [error, setError] = useState('');
  const ref = useRef(null);

  function cargar() {
    listNotifications({ unreadOnly: false })
      .then(setNotificaciones)
      .catch(e => setError(e.message));
  }

  useEffect(() => {
    cargar();
    const intervalo = setInterval(cargar, POLL_MS);
    return () => clearInterval(intervalo);
  }, []);

  useEffect(() => {
    function alClickAfuera(e) {
      if (ref.current && !ref.current.contains(e.target)) setAbierto(false);
    }
    document.addEventListener('mousedown', alClickAfuera);
    return () => document.removeEventListener('mousedown', alClickAfuera);
  }, []);

  const noLeidas = notificaciones.filter(n => !n.read).length;

  async function marcarUna(n) {
    if (n.read) return;
    try {
      await markNotificationRead(n.id);
      setNotificaciones(ns => ns.map(x => x.id === n.id ? { ...x, read: true } : x));
    } catch (e) {
      setError(e.message);
    }
  }

  async function marcarTodas() {
    try {
      await markAllNotificationsRead();
      setNotificaciones(ns => ns.map(x => ({ ...x, read: true })));
    } catch (e) {
      setError(e.message);
    }
  }

  return (
    <div ref={ref} style={{ position: 'relative' }}>
      <button onClick={() => setAbierto(a => !a)} title="Notificaciones"
        style={{ background: 'transparent', border: 'none', cursor: 'pointer', position: 'relative', padding: 6, display: 'grid', placeItems: 'center' }}>
        <Ic d={ICONS.bell} size={18} stroke={C.textMuted} />
        {noLeidas > 0 && (
          <span style={{ position: 'absolute', top: 2, right: 2, minWidth: 15, height: 15, borderRadius: 8, background: C.repair, color: '#fff', fontSize: 9.5, fontWeight: 700, display: 'grid', placeItems: 'center', padding: '0 3px' }}>
            {noLeidas > 9 ? '9+' : noLeidas}
          </span>
        )}
      </button>

      {abierto && (
        <div style={{ position: 'absolute', right: 0, top: '100%', marginTop: 8, width: 320, maxHeight: 380, overflowY: 'auto', background: '#fff', border: `1px solid ${C.border}`, borderRadius: 8, boxShadow: '0 8px 24px rgba(15,23,42,.12)', zIndex: 60, fontFamily: FONT }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '10px 14px', borderBottom: `1px solid ${C.border}` }}>
            <span style={{ fontSize: 12.5, fontWeight: 700, color: C.text }}>Notificaciones</span>
            {noLeidas > 0 && (
              <button onClick={marcarTodas} style={{ background: 'transparent', border: 'none', cursor: 'pointer', fontSize: 11, color: C.erp, fontWeight: 600 }}>
                Marcar todas
              </button>
            )}
          </div>
          {error && <div style={{ padding: 14, fontSize: 12, color: '#B3261E' }}>{error}</div>}
          {notificaciones.length === 0 && !error && (
            <div style={{ padding: 20, fontSize: 12.5, color: C.textMuted, textAlign: 'center' }}>Sin notificaciones.</div>
          )}
          {notificaciones.map(n => (
            <div key={n.id} onClick={() => marcarUna(n)}
              style={{ padding: '10px 14px', borderBottom: `1px solid ${C.border}`, cursor: n.read ? 'default' : 'pointer', background: n.read ? '#fff' : '#F3F8FE' }}>
              <div style={{ fontSize: 12, fontWeight: 650, color: C.text }}>{n.title}</div>
              <div style={{ fontSize: 11.5, color: C.textMuted, marginTop: 2 }}>{n.message}</div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
```

- [ ] **Step 2: Wire it into `TopBar.jsx`**

Replace the full contents of `TopBar.jsx` with:
```jsx
import { C } from '../theme.js';
import NotificationBell from './NotificationBell.jsx';

export default function TopBar() {
  return (
    <header style={{ borderBottom: `1px solid ${C.border}`, background: '#fff', flexShrink: 0 }}>
      <div style={{ padding: '16px 28px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
        <h1 style={{ fontSize: 18, fontWeight: 650, letterSpacing: -0.3, margin: 0 }}>
          Resultados de ejecución
        </h1>
        <NotificationBell />
      </div>
    </header>
  );
}
```
(The title text is unchanged — `TopBar` doesn't vary its title per tab today, and fixing that is out of scope for this plan.)

- [ ] **Step 3: Verify the app builds and starts**

Run: `npm run build` (from `Frontend_RasiReport/`)
Expected: build succeeds. Then run `npm run dev`, open the app, log in, and confirm the bell icon renders in the top-right corner without console errors (it will show "Sin notificaciones." until Task 19's calendar creates some).

- [ ] **Step 4: Commit**

```bash
cd Frontend_RasiReport
git add src/components/NotificationBell.jsx src/components/TopBar.jsx
git commit -m "feat: add notification bell to the top bar"
```

---

## Task 18: Frontend — `statusStyle.js` + `DayPanel.jsx`

**Files:**
- Create: `Frontend_RasiReport/src/screens/execution/statusStyle.js`
- Create: `Frontend_RasiReport/src/screens/execution/DayPanel.jsx`

**Interfaces:**
- Consumes: `listProjects`, `listAssignableUsers`, `listModuleOptions`, `createSchedule`, `setScheduleActive` (Task 15).
- Produces: `estiloOcurrencia(status: string): {label, color, soft}`. `<DayPanel fecha ocurrencias puedeProgramar onClose onGuardado />` — a slide-over (same visual pattern as the existing `RunDetailPanel.jsx`) showing a day's occurrences and, if `puedeProgramar`, a form to create a new schedule anchored to that day. Used by Task 19 (`ExecutionTab.jsx`).

- [ ] **Step 1: Create `statusStyle.js`**

```js
import { C } from '../../theme.js';

export const ESTADOS_OCURRENCIA = {
  SCHEDULED: { label: 'Programada', color: C.erp, soft: C.erpSoft },
  ON_TIME:   { label: 'A tiempo',   color: C.done, soft: C.doneSoft },
  LATE:      { label: 'Atrasada',   color: C.inProgress, soft: C.inProgressSoft },
  OVERDUE:   { label: 'Incumplida', color: C.repair, soft: C.repairSoft },
  CANCELLED: { label: 'Cancelada',  color: C.notStarted, soft: C.notStartedSoft },
};

export function estiloOcurrencia(status) {
  return ESTADOS_OCURRENCIA[status] || ESTADOS_OCURRENCIA.SCHEDULED;
}
```

- [ ] **Step 2: Create `DayPanel.jsx`**

```jsx
import { useEffect, useState } from 'react';
import { C, FONT, lbl, btnPrimary, btnGhost } from '../../theme.js';
import { estiloOcurrencia } from './statusStyle.js';
import { listProjects, listAssignableUsers, listModuleOptions, createSchedule, setScheduleActive } from '../../api/executions.js';

const campo = {
  width: '100%', padding: '8px 10px', border: `1px solid ${C.border}`, borderRadius: 6,
  fontSize: 13, fontFamily: FONT, color: C.text, background: '#fff', outline: 'none',
};

const DIAS = [
  { value: 'MONDAY', label: 'Lun' }, { value: 'TUESDAY', label: 'Mar' }, { value: 'WEDNESDAY', label: 'Mié' },
  { value: 'THURSDAY', label: 'Jue' }, { value: 'FRIDAY', label: 'Vie' }, { value: 'SATURDAY', label: 'Sáb' },
  { value: 'SUNDAY', label: 'Dom' },
];

const formVacio = (fecha) => ({
  projectId: '', moduleId: '', assignedToId: '', title: '', notes: '',
  recurrenceType: 'ONCE', weekdays: [], dayOfMonth: 1, intervalDays: 7,
  startDate: fecha, endDate: '',
});

export default function DayPanel({ fecha, ocurrencias, puedeProgramar, onClose, onGuardado }) {
  const [mostrarForm, setMostrarForm] = useState(false);
  const [proyectos, setProyectos] = useState([]);
  const [usuarios, setUsuarios] = useState([]);
  const [modulos, setModulos] = useState([]);
  const [form, setForm] = useState(formVacio(fecha));
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!mostrarForm) return;
    listProjects().then(setProyectos).catch(e => setError(e.message));
    listAssignableUsers().then(setUsuarios).catch(e => setError(e.message));
  }, [mostrarForm]);

  useEffect(() => {
    if (!form.projectId) { setModulos([]); return; }
    listModuleOptions(form.projectId).then(setModulos).catch(() => setModulos([]));
  }, [form.projectId]);

  const editar = (campoNombre) => (e) => setForm(f => ({ ...f, [campoNombre]: e.target.value }));

  function alternarDia(dia) {
    setForm(f => ({
      ...f,
      weekdays: f.weekdays.includes(dia) ? f.weekdays.filter(d => d !== dia) : [...f.weekdays, dia],
    }));
  }

  async function enviar(e) {
    e.preventDefault();
    setError('');
    setGuardando(true);
    try {
      await createSchedule({
        projectId: Number(form.projectId),
        moduleId: form.moduleId ? Number(form.moduleId) : null,
        assignedToId: Number(form.assignedToId),
        title: form.title,
        notes: form.notes || null,
        recurrenceType: form.recurrenceType,
        weekdays: form.recurrenceType === 'WEEKLY' ? form.weekdays : null,
        dayOfMonth: form.recurrenceType === 'MONTHLY' ? Number(form.dayOfMonth) : null,
        intervalDays: form.recurrenceType === 'CUSTOM_INTERVAL' ? Number(form.intervalDays) : null,
        startDate: form.startDate,
        endDate: form.endDate || null,
      });
      onGuardado();
    } catch (err) {
      setError(err.message);
    } finally {
      setGuardando(false);
    }
  }

  async function pausar(scheduleId) {
    setError('');
    try {
      await setScheduleActive(scheduleId, false);
      onGuardado();
    } catch (err) {
      setError(err.message);
    }
  }

  return (
    <div onClick={onClose} style={{ position: 'fixed', inset: 0, background: 'rgba(15,23,42,.45)', display: 'flex', justifyContent: 'flex-end', zIndex: 50 }}>
      <div onClick={e => e.stopPropagation()} style={{ width: 'min(480px, 92vw)', background: '#fff', height: '100%', overflowY: 'auto', boxShadow: '-8px 0 24px rgba(0,0,0,.12)' }}>
        <div style={{ padding: '18px 22px', borderBottom: `1px solid ${C.border}`, display: 'flex', alignItems: 'center', gap: 12 }}>
          <div style={{ flex: 1 }}>
            <div style={{ fontSize: 14, fontWeight: 650 }}>{fecha}</div>
            <div style={{ fontSize: 11.5, color: C.textMuted, marginTop: 3 }}>{ocurrencias.length} ejecución(es) programada(s)</div>
          </div>
          <button onClick={onClose} style={{ background: 'transparent', border: 'none', cursor: 'pointer', fontSize: 20, color: C.textMuted, lineHeight: 1 }}>×</button>
        </div>

        <div style={{ padding: '14px 22px' }}>
          {ocurrencias.length === 0 && <div style={{ fontSize: 12.5, color: C.textMuted, padding: '10px 0' }}>No hay ejecuciones programadas este día.</div>}
          {ocurrencias.map(o => {
            const est = estiloOcurrencia(o.status);
            return (
              <div key={o.id} style={{ border: `1px solid ${C.border}`, borderRadius: 8, padding: 12, marginBottom: 10 }}>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 6 }}>
                  <span style={{ fontSize: 13, fontWeight: 650 }}>{o.title}</span>
                  <span style={{ fontSize: 10.5, fontWeight: 700, padding: '3px 8px', borderRadius: 10, background: est.soft, color: est.color }}>{est.label}</span>
                </div>
                <div style={{ fontSize: 11.5, color: C.textMuted }}>
                  {o.projectName}{o.moduleName ? ` · ${o.moduleName}` : ''} · {o.assignedToName}
                </div>
                {puedeProgramar && o.status === 'SCHEDULED' && (
                  <button type="button" onClick={() => pausar(o.scheduleId)}
                    style={{ ...btnGhost, padding: '3px 8px', fontSize: 10.5, marginTop: 8 }}>
                    Pausar programación
                  </button>
                )}
              </div>
            );
          })}
        </div>

        {puedeProgramar && (
          <div style={{ padding: '0 22px 22px' }}>
            {!mostrarForm && (
              <button onClick={() => setMostrarForm(true)} style={btnPrimary}>+ Nueva ejecución</button>
            )}
            {mostrarForm && (
              <form onSubmit={enviar} style={{ border: `1px solid ${C.border}`, borderRadius: 8, padding: 16, marginTop: 8 }}>
                <div style={{ fontSize: 13, fontWeight: 650, marginBottom: 12 }}>Programar ejecución</div>

                <label style={lbl} htmlFor="ex-title">Título</label>
                <input id="ex-title" style={campo} value={form.title} onChange={editar('title')} required maxLength={150} />

                <div style={{ height: 10 }} />
                <label style={lbl} htmlFor="ex-project">Proyecto</label>
                <select id="ex-project" style={campo} value={form.projectId} onChange={editar('projectId')} required>
                  <option value="">Seleccioná un proyecto</option>
                  {proyectos.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}
                </select>

                <div style={{ height: 10 }} />
                <label style={lbl} htmlFor="ex-module">Módulo (opcional)</label>
                <select id="ex-module" style={campo} value={form.moduleId} onChange={editar('moduleId')} disabled={!form.projectId}>
                  <option value="">Sin módulo específico</option>
                  {modulos.map(m => <option key={m.id} value={m.id}>{m.name}</option>)}
                </select>

                <div style={{ height: 10 }} />
                <label style={lbl} htmlFor="ex-assignee">Asignado a</label>
                <select id="ex-assignee" style={campo} value={form.assignedToId} onChange={editar('assignedToId')} required>
                  <option value="">Seleccioná un QA</option>
                  {usuarios.map(u => <option key={u.id} value={u.id}>{u.fullName}</option>)}
                </select>

                <div style={{ height: 10 }} />
                <label style={lbl} htmlFor="ex-recurrence">Recurrencia</label>
                <select id="ex-recurrence" style={campo} value={form.recurrenceType} onChange={editar('recurrenceType')}>
                  <option value="ONCE">Una vez</option>
                  <option value="WEEKLY">Semanal</option>
                  <option value="MONTHLY">Mensual</option>
                  <option value="CUSTOM_INTERVAL">Cada N días</option>
                </select>

                {form.recurrenceType === 'WEEKLY' && (
                  <div style={{ display: 'flex', gap: 6, marginTop: 10, flexWrap: 'wrap' }}>
                    {DIAS.map(d => (
                      <button type="button" key={d.value} onClick={() => alternarDia(d.value)}
                        style={{ ...btnGhost, padding: '5px 9px', fontSize: 11,
                          background: form.weekdays.includes(d.value) ? C.erp : '#fff',
                          color: form.weekdays.includes(d.value) ? '#fff' : C.text,
                          borderColor: form.weekdays.includes(d.value) ? C.erp : C.borderStrong }}>
                        {d.label}
                      </button>
                    ))}
                  </div>
                )}

                {form.recurrenceType === 'MONTHLY' && (
                  <>
                    <div style={{ height: 10 }} />
                    <label style={lbl} htmlFor="ex-dom">Día del mes</label>
                    <input id="ex-dom" type="number" min={1} max={31} style={campo} value={form.dayOfMonth} onChange={editar('dayOfMonth')} />
                  </>
                )}

                {form.recurrenceType === 'CUSTOM_INTERVAL' && (
                  <>
                    <div style={{ height: 10 }} />
                    <label style={lbl} htmlFor="ex-interval">Cada cuántos días</label>
                    <input id="ex-interval" type="number" min={1} style={campo} value={form.intervalDays} onChange={editar('intervalDays')} />
                  </>
                )}

                <div style={{ height: 10 }} />
                <label style={lbl} htmlFor="ex-start">Fecha de inicio</label>
                <input id="ex-start" type="date" style={campo} value={form.startDate} onChange={editar('startDate')} required />

                {form.recurrenceType !== 'ONCE' && (
                  <>
                    <div style={{ height: 10 }} />
                    <label style={lbl} htmlFor="ex-end">Fecha de fin (opcional)</label>
                    <input id="ex-end" type="date" style={campo} value={form.endDate} onChange={editar('endDate')} />
                  </>
                )}

                <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 16 }}>
                  <button type="submit" disabled={guardando} style={{ ...btnPrimary, opacity: guardando ? .6 : 1 }}>
                    {guardando ? 'Guardando…' : 'Programar'}
                  </button>
                  <button type="button" onClick={() => setMostrarForm(false)} style={btnGhost}>Cancelar</button>
                </div>
                {error && <div role="alert" style={{ fontSize: 12, color: '#B3261E', marginTop: 10 }}>{error}</div>}
              </form>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
```

- [ ] **Step 3: Verify the app builds**

Run: `npm run build` (from `Frontend_RasiReport/`)
Expected: build succeeds. (Not wired into the UI yet — Task 19 does that; this step just proves no syntax errors.)

- [ ] **Step 4: Commit**

```bash
cd Frontend_RasiReport
git add src/screens/execution/statusStyle.js src/screens/execution/DayPanel.jsx
git commit -m "feat: add day-detail panel with schedule creation form"
```

---

## Task 19: Frontend — `ExecutionTab.jsx` (the calendar)

**Files:**
- Create: `Frontend_RasiReport/src/screens/ExecutionTab.jsx`

**Interfaces:**
- Consumes: `listOccurrences` (Task 15), `monthGrid`/`addMonths`/`monthLabel`/`NOMBRES_DIA`/`toISODate` (Task 16), `estiloOcurrencia` (Task 18), `<DayPanel/>` (Task 18), `puedeProgramarEjecuciones` (Task 14), `useApp()` (existing `AppContext`).
- Produces: `<ExecutionTab />` — the full calendar screen. Wired into the app by Task 20.

- [ ] **Step 1: Create `ExecutionTab.jsx`**

```jsx
import { useEffect, useMemo, useState } from 'react';
import { C, btnGhost } from '../theme.js';
import { useApp } from '../context/AppContext.jsx';
import { puedeProgramarEjecuciones } from '../auth/access.js';
import { listOccurrences } from '../api/executions.js';
import { monthGrid, addMonths, monthLabel, NOMBRES_DIA, toISODate } from './execution/calendarMath.js';
import { estiloOcurrencia } from './execution/statusStyle.js';
import DayPanel from './execution/DayPanel.jsx';

const LEYENDA = [
  { estado: 'SCHEDULED', label: 'Programada' },
  { estado: 'ON_TIME', label: 'A tiempo' },
  { estado: 'LATE', label: 'Atrasada' },
  { estado: 'OVERDUE', label: 'Incumplida' },
];

export default function ExecutionTab() {
  const { session } = useApp();
  const puedeProgramar = puedeProgramarEjecuciones(session?.role);

  const hoy = new Date();
  const [cursor, setCursor] = useState({ year: hoy.getFullYear(), month: hoy.getMonth() });
  const [ocurrencias, setOcurrencias] = useState([]);
  const [cargando, setCargando] = useState(true);
  const [error, setError] = useState('');
  const [recarga, setRecarga] = useState(0);
  const [diaSeleccionado, setDiaSeleccionado] = useState(null);

  const semanas = useMemo(() => monthGrid(cursor.year, cursor.month), [cursor]);

  useEffect(() => {
    const desde = semanas[0][0].iso;
    const hasta = semanas.at(-1).at(-1).iso;
    let vigente = true;
    setCargando(true);
    setError('');
    listOccurrences(desde, hasta)
      .then(r => { if (vigente) setOcurrencias(r); })
      .catch(e => { if (vigente) setError(e.message); })
      .finally(() => { if (vigente) setCargando(false); });
    return () => { vigente = false; };
  }, [semanas, recarga]);

  const porDia = useMemo(() => {
    const mapa = {};
    for (const o of ocurrencias) {
      if (o.status === 'CANCELLED') continue;
      (mapa[o.dueDate] ||= []).push(o);
    }
    return mapa;
  }, [ocurrencias]);

  const hoyIso = toISODate(new Date());

  return (
    <div style={{ padding: '22px 26px' }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 18 }}>
        <div>
          <h1 style={{ fontSize: 18, fontWeight: 700, color: C.text, margin: '0 0 4px' }}>Ejecución</h1>
          <div style={{ fontSize: 12.5, color: C.textMuted }}>Calendario de ejecuciones programadas.</div>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <button onClick={() => setCursor(c => addMonths(c.year, c.month, -1))} style={btnGhost}>‹</button>
          <div style={{ fontSize: 13, fontWeight: 650, minWidth: 150, textAlign: 'center' }}>{monthLabel(cursor.year, cursor.month)}</div>
          <button onClick={() => setCursor(c => addMonths(c.year, c.month, 1))} style={btnGhost}>›</button>
        </div>
      </div>

      <div style={{ display: 'flex', gap: 16, marginBottom: 14, fontSize: 11.5, color: C.textMuted, flexWrap: 'wrap' }}>
        {LEYENDA.map(({ estado, label }) => (
          <span key={estado} style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <span style={{ width: 9, height: 9, borderRadius: '50%', background: estiloOcurrencia(estado).color }} />
            {label}
          </span>
        ))}
      </div>

      {error && <div role="alert" style={{ fontSize: 12.5, color: '#B3261E', marginBottom: 12 }}>{error}</div>}

      <div style={{ background: C.card, border: `1px solid ${C.border}`, borderRadius: 8, overflow: 'hidden', opacity: cargando ? .6 : 1 }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', background: '#F8FAFC', borderBottom: `1px solid ${C.border}` }}>
          {NOMBRES_DIA.map(d => (
            <div key={d} style={{ padding: '9px 0', textAlign: 'center', fontSize: 11, fontWeight: 700, color: C.textMuted, textTransform: 'uppercase' }}>{d}</div>
          ))}
        </div>
        {semanas.map((semana, i) => (
          <div key={i} style={{ display: 'grid', gridTemplateColumns: 'repeat(7, 1fr)', borderBottom: i < semanas.length - 1 ? `1px solid ${C.border}` : 'none' }}>
            {semana.map(dia => {
              const items = porDia[dia.iso] || [];
              return (
                <div key={dia.iso} onClick={() => setDiaSeleccionado(dia.iso)}
                  style={{ minHeight: 92, padding: 8, borderRight: `1px solid ${C.border}`, cursor: 'pointer',
                    background: dia.iso === hoyIso ? C.erpSoft : '#fff', opacity: dia.inMonth ? 1 : .45 }}>
                  <div style={{ fontSize: 11.5, fontWeight: dia.iso === hoyIso ? 700 : 600, color: dia.iso === hoyIso ? C.erp : C.text, marginBottom: 6 }}>
                    {dia.date.getDate()}
                  </div>
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 3 }}>
                    {items.slice(0, 3).map(o => (
                      <div key={o.id} style={{ fontSize: 10, padding: '2px 5px', borderRadius: 4,
                        background: estiloOcurrencia(o.status).soft, color: estiloOcurrencia(o.status).color,
                        fontWeight: 650, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                        {o.assignedToName}
                      </div>
                    ))}
                    {items.length > 3 && <div style={{ fontSize: 10, color: C.textMuted }}>+{items.length - 3} más</div>}
                  </div>
                </div>
              );
            })}
          </div>
        ))}
      </div>

      {diaSeleccionado && (
        <DayPanel
          fecha={diaSeleccionado}
          ocurrencias={porDia[diaSeleccionado] || []}
          puedeProgramar={puedeProgramar}
          onClose={() => setDiaSeleccionado(null)}
          onGuardado={() => { setRecarga(r => r + 1); setDiaSeleccionado(null); }}
        />
      )}
    </div>
  );
}
```

- [ ] **Step 2: Verify the app builds**

Run: `npm run build` (from `Frontend_RasiReport/`)
Expected: build succeeds. (Still not reachable from the UI — Task 20 adds the nav entry.)

- [ ] **Step 3: Commit**

```bash
cd Frontend_RasiReport
git add src/screens/ExecutionTab.jsx
git commit -m "feat: add ExecutionTab calendar screen"
```

---

## Task 20: Frontend — wire it into navigation

**Files:**
- Modify: `Frontend_RasiReport/src/components/Icon.jsx`
- Modify: `Frontend_RasiReport/src/components/Sidebar.jsx`
- Modify: `Frontend_RasiReport/src/screens/MainApp.jsx`

**Interfaces:**
- Consumes: `ExecutionTab` (Task 19).
- Produces: the "Ejecución" tab reachable from the sidebar for every authenticated role.

- [ ] **Step 1: Add a calendar icon to `Icon.jsx`**

In `ICONS` (in `Icon.jsx`), add a new entry (any position in the object):
```js
  calendar: 'M8 2v4M16 2v4M3 10h18M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z',
```

- [ ] **Step 2: Add the nav item to `Sidebar.jsx`**

In `Sidebar.jsx`, the `navItems` array currently is:
```js
  const navItems = [
    { id: 'results', label: 'Resultados', icon: ICONS.check },
    { id: 'metrics', label: 'Métricas', icon: ICONS.chart },
    ...(puedeGestionarUsuarios(session?.role)
      ? [{ id: 'users', label: 'Usuarios', icon: ICONS.users }]
      : []),
  ];
```
Add `execution` between `metrics` and the conditional `users` entry — it's visible to every role (read-only for those who can't schedule; `DayPanel` itself hides the create controls):
```js
  const navItems = [
    { id: 'results', label: 'Resultados', icon: ICONS.check },
    { id: 'metrics', label: 'Métricas', icon: ICONS.chart },
    { id: 'execution', label: 'Ejecución', icon: ICONS.calendar },
    ...(puedeGestionarUsuarios(session?.role)
      ? [{ id: 'users', label: 'Usuarios', icon: ICONS.users }]
      : []),
  ];
```

- [ ] **Step 3: Add the tab to `MainApp.jsx`**

In `MainApp.jsx`, add the import:
```js
import ExecutionTab from './ExecutionTab.jsx';
```
And render it alongside the other tabs:
```jsx
        <div style={{ flex: 1, overflow: 'auto' }}>
          {tab === 'results' && <ResultsTab />}
          {tab === 'metrics' && <MetricsTab />}
          {tab === 'execution' && <ExecutionTab />}
          {tab === 'users' && <UsersTab />}
        </div>
```

- [ ] **Step 4: Manual verification**

Run: `npm run dev` (from `Frontend_RasiReport/`, with the backend also running — `mvn spring-boot:run` from `ReportRas_Backe/`)
- Log in as a `QA_LEAD` or `INFRA` user. Confirm "Ejecución" appears in the sidebar.
- Click it: confirm the month calendar renders with today highlighted.
- Click a day: confirm the side panel opens, shows "No hay ejecuciones programadas este día.", and shows "+ Nueva ejecución".
- Create a `WEEKLY` schedule with today's weekday selected, starting today: confirm the panel closes, the calendar reloads, and today's cell shows a colored chip with the assignee's name.
- Click the chip's day again: confirm "Pausar programación" appears and pausing it removes the chip after reload.
- Log in as a `QA_ANALYST` user: confirm the calendar is visible but no "+ Nueva ejecución" button appears in the day panel.

- [ ] **Step 5: Run the full frontend test suite**

Run: `npm test` (from `Frontend_RasiReport/`)
Expected: all tests pass (existing `access.test.js` cases + Task 14's additions + Task 16's `calendarMath.test.js`).

- [ ] **Step 6: Commit**

```bash
cd Frontend_RasiReport
git add src/components/Icon.jsx src/components/Sidebar.jsx src/screens/MainApp.jsx
git commit -m "feat: wire the Ejecución tab into navigation"
```

---

## Final check

- [ ] Run `mvn test` from `ReportRas_Backe/` — full backend suite green.
- [ ] Run `npm test` from `Frontend_RasiReport/` — full frontend suite green.
- [ ] Run `npm run build` from `Frontend_RasiReport/` — production build succeeds.
- [ ] Manually walk through Task 20 Step 4 end-to-end once more with the built app if anything changed after that task.
