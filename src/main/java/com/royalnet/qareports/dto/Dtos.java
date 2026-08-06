package com.royalnet.qareports.dto;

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

// ─── Auth ──────────────────────────────────────────────────────────────────

public class Dtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LoginRequest {
        @NotBlank private String username;
        @NotBlank private String password;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CreateUserRequest {
        @NotBlank @Size(min=3, max=50) private String username;
        @NotBlank @Email                private String email;
        @NotBlank @Size(min=8)          private String password;
        @NotBlank @Size(max=100)        private String fullName;
        private UserRole role;
    }

    /** Vista de un usuario hacia afuera. Nunca lleva la contraseña, ni su hash. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class UserResponse {
        private Long id;
        private String username;
        private String email;
        private String fullName;
        private UserRole role;
        private boolean active;
        private LocalDateTime createdAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SetActiveRequest {
        @NotNull private Boolean active;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class AuthResponse {
        private String token;
        private String username;
        private String fullName;
        private UserRole role;
        private String type = "Bearer";
    }

    // ─── Module ──────────────────────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ModuleRequest {
        @NotBlank @Size(max=150)
        private String name;

        @Size(max=500)
        private String description;

        @NotNull
        private ProjectType projectType;

        @NotNull
        private ModuleStatus status;

        @Min(0) @Max(100)
        private Integer coverage;

        @Size(max=100)
        private String assignee;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ModuleStatusRequest {
        @NotNull private ModuleStatus status;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ModuleResponse {
        private Long id;
        private String name;
        private String description;
        private ProjectType projectType;
        private ModuleStatus status;
        private Integer coverage;
        private String assignee;
        private String driveFolderId;
        private int fileCount;
        private List<FileResponse> files;
        private String createdBy;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ModuleOptionResponse {
        private Long id;
        private String name;
    }

    // ─── File ────────────────────────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class FileResponse {
        private Long id;
        private String originalName;
        private String mimeType;
        private Long sizeBytes;
        private String driveFileId;
        private String driveViewUrl;
        private String uploadedBy;
        private LocalDateTime uploadedAt;
    }

    // ─── Stats ───────────────────────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ProjectStats {
        private ProjectType projectType;
        private long total;
        private Map<ModuleStatus, Long> byStatus;
        private double avgCoverage;
        private long totalFiles;
    }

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
        private String notes;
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
        private Long scheduleId;
        private Long occurrenceId;
        private LocalDate targetDate;
        private LocalDate dueDate;
        private boolean read;
        private LocalDateTime createdAt;
    }

    // ─── Ingesta ─────────────────────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SyncModulesRequest {
        @NotBlank @Size(max=500) private String repoUrl;
        @NotBlank @Size(max=150) private String projectName;
        private List<String> modules;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunTestDto {
        private String id;
        private String name;
        private String status;
        private Long durationMs;
        private String error;
        private Integer retry;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunRequest {
        @NotBlank @Size(max=100)  private String runId;
        @NotBlank @Size(max=500)  private String repoUrl;
        @Size(max=150)            private String projectName;
        private LocalDateTime startedAt;
        private LocalDateTime finishedAt;
        @Size(max=20)             private String mode;
        private Integer total;
        private Integer passed;
        private Integer failed;
        private Integer skipped;
        private Long durationMs;
        private boolean discardedByQa;
        private List<RunTestDto> tests;
    }

    // ─── Lectura de corridas (panel del líder) ───────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunProjectRef {
        private Long id;
        private String name;
        private String repoUrl;
    }

    /** Puede ser null: IngestService guarda la corrida aunque el usuario no exista. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunUserRef {
        private String username;
        private String fullName;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunSummary {
        private Long id;
        private String runId;
        private RunProjectRef project;
        private RunUserRef user;
        private String mode;
        private LocalDateTime startedAt;
        private LocalDateTime finishedAt;
        private LocalDateTime receivedAt;
        private Long durationMs;
        private Integer total;
        private Integer passed;
        private Integer failed;
        private Integer skipped;
        private boolean discardedByQa;
    }

    /** module es null cuando el spec vive en la raíz del repo (sin módulo). */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunResultDto {
        private Long id;
        private String testId;
        private String name;
        private String specFile;
        private RunModuleRef module;
        private String status;
        private Long durationMs;
        private boolean flaky;
        private String error;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunModuleRef {
        private Long id;
        private String name;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunDetail {
        private Long id;
        private String runId;
        private RunProjectRef project;
        private RunUserRef user;
        private String mode;
        private LocalDateTime startedAt;
        private LocalDateTime finishedAt;
        private LocalDateTime receivedAt;
        private Long durationMs;
        private Integer total;
        private Integer passed;
        private Integer failed;
        private Integer skipped;
        private boolean discardedByQa;
        private List<RunResultDto> results;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunPage {
        private List<RunSummary> content;
        private int page;
        private int size;
        private long totalElements;
        private int totalPages;
    }

    // ─── Métricas (panel del líder) ──────────────────────────────────────────

    /** Nulos donde no hay datos: `null` significa "no se puede calcular", 0 significa "midió cero". */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class StatsGeneral {
        private long totalRuns;
        private Double passRate;
        private long runsWithFailures;
        private Long avgDurationMs;
        private long passed;
        private long failed;
        private long skipped;
    }

    /** username y fullName van en null para el grupo de corridas sin usuario. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class StatsByUser {
        private String username;
        private String fullName;
        private long runs;
        private Double passRate;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class StatsByProject {
        private Long projectId;
        private String name;
        private long runs;
        private Double passRate;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class StatsTrendPoint {
        private LocalDate weekStart;
        private long runs;
        private Double passRate;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RunStats {
        private StatsGeneral general;
        private List<StatsByUser> byUser;
        private List<StatsByProject> byProject;
        private List<StatsTrendPoint> trend;
    }

    // ─── Generic ─────────────────────────────────────────────────────────────

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class ApiResponse<T> {
        private boolean success;
        private String message;
        private T data;

        public static <T> ApiResponse<T> ok(T data) {
            return ApiResponse.<T>builder().success(true).data(data).build();
        }
        public static <T> ApiResponse<T> ok(String message, T data) {
            return ApiResponse.<T>builder().success(true).message(message).data(data).build();
        }
        public static <T> ApiResponse<T> error(String message) {
            return ApiResponse.<T>builder().success(false).message(message).build();
        }
    }
}
