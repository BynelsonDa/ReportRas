package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.ProjectType;
import com.royalnet.qareports.service.QaModuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/modules")
@RequiredArgsConstructor
public class ModuleController {

    private final QaModuleService moduleService;

    // GET /api/modules?project=ERP&status=IN_PROGRESS
    @GetMapping
    public ResponseEntity<ApiResponse<List<ModuleResponse>>> getModules(
            @RequestParam ProjectType project,
            @RequestParam(required = false) ModuleStatus status) {

        return ResponseEntity.ok(ApiResponse.ok(
                moduleService.getModulesByProject(project, status)
        ));
    }

    // GET /api/modules/by-project/{projectId} — opciones livianas para selects (las usa el módulo Ejecución)
    @GetMapping("/by-project/{projectId}")
    public ResponseEntity<ApiResponse<List<ModuleOptionResponse>>> getModuleOptions(@PathVariable Long projectId) {
        return ResponseEntity.ok(ApiResponse.ok(moduleService.getModuleOptionsByProject(projectId)));
    }

    // GET /api/modules/{id}
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ModuleResponse>> getModule(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(moduleService.getModuleById(id)));
    }

    // POST /api/modules
    @PostMapping
    public ResponseEntity<ApiResponse<ModuleResponse>> createModule(
            @Valid @RequestBody ModuleRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {

        return ResponseEntity.ok(ApiResponse.ok(
                "Módulo creado correctamente",
                moduleService.createModule(request, userDetails.getUsername())
        ));
    }

    // PUT /api/modules/{id}
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ModuleResponse>> updateModule(
            @PathVariable Long id,
            @Valid @RequestBody ModuleRequest request) {

        return ResponseEntity.ok(ApiResponse.ok(
                "Módulo actualizado",
                moduleService.updateModule(id, request)
        ));
    }

    // PATCH /api/modules/{id}/status  — cambio rápido de estado
    @PatchMapping("/{id}/status")
    public ResponseEntity<ApiResponse<ModuleResponse>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody ModuleStatusRequest request) {

        return ResponseEntity.ok(ApiResponse.ok(
                "Estado actualizado",
                moduleService.updateStatus(id, request)
        ));
    }

    // DELETE /api/modules/{id}
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteModule(@PathVariable Long id) {
        moduleService.deleteModule(id);
        return ResponseEntity.ok(ApiResponse.ok("Módulo eliminado", null));
    }

    // POST /api/modules/{id}/files  — subir grabación Playwright a Drive
    @PostMapping("/{id}/files")
    public ResponseEntity<ApiResponse<FileResponse>> uploadFile(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal UserDetails userDetails) {

        return ResponseEntity.ok(ApiResponse.ok(
                "Archivo subido a Google Drive",
                moduleService.uploadFile(id, file, userDetails.getUsername())
        ));
    }

    // DELETE /api/modules/{id}/files/{fileId}
    @DeleteMapping("/{id}/files/{fileId}")
    public ResponseEntity<ApiResponse<Void>> deleteFile(
            @PathVariable Long id,
            @PathVariable Long fileId) {

        moduleService.deleteFile(id, fileId);
        return ResponseEntity.ok(ApiResponse.ok("Archivo eliminado", null));
    }

    // GET /api/modules/stats?project=ERP
    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<ProjectStats>> getStats(@RequestParam ProjectType project) {
        return ResponseEntity.ok(ApiResponse.ok(moduleService.getStats(project)));
    }
}
