package com.royalnet.qareports.dto;

import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.ProjectType;
import com.royalnet.qareports.enums.UserRole;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

// ─── Auth ──────────────────────────────────────────────────────────────────

public class Dtos {

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class LoginRequest {
        @NotBlank private String username;
        @NotBlank private String password;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class RegisterRequest {
        @NotBlank @Size(min=3, max=50) private String username;
        @NotBlank @Email                private String email;
        @NotBlank @Size(min=8)          private String password;
        @NotBlank @Size(max=100)        private String fullName;
        private UserRole role;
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
