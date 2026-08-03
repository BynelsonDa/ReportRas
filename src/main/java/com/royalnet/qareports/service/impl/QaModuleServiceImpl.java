package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.entity.ModuleFile;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.ProjectType;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.ModuleFileRepository;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.QaModuleRepository;
import com.royalnet.qareports.repository.UserRepository;
import com.royalnet.qareports.service.GoogleDriveService;
import com.royalnet.qareports.service.QaModuleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class QaModuleServiceImpl implements QaModuleService {

    private final QaModuleRepository moduleRepository;
    private final ModuleFileRepository fileRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final GoogleDriveService driveService;

    @Override
    @Transactional(readOnly = true)
    public List<ModuleResponse> getModulesByProject(ProjectType projectType, ModuleStatus status) {
        List<QaModule> modules = (status != null)
                ? moduleRepository.findByProjectTypeAndStatusOrderByUpdatedAtDesc(projectType, status)
                : moduleRepository.findByProjectTypeOrderByUpdatedAtDesc(projectType);

        return modules.stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ModuleOptionResponse> getModuleOptionsByProject(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Proyecto no encontrado"));
        return moduleRepository.findByProjectOrderByNameAsc(project).stream()
                .map(module -> ModuleOptionResponse.builder()
                        .id(module.getId())
                        .name(module.getName())
                        .build())
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ModuleResponse getModuleById(Long id) {
        QaModule module = findModuleOrThrow(id);
        return toResponseWithFiles(module);
    }

    @Override
    public ModuleResponse createModule(ModuleRequest request, String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        QaModule module = QaModule.builder()
                .name(request.getName())
                .description(request.getDescription())
                .projectType(request.getProjectType())
                .status(request.getStatus() != null ? request.getStatus() : ModuleStatus.NOT_STARTED)
                .coverage(request.getCoverage() != null ? request.getCoverage() : 0)
                .assignee(request.getAssignee())
                .createdBy(user)
                .build();

        // Crear carpeta en Drive para este módulo
        try {
            String folderName = driveFolderPrefix(module) + "_" + request.getName();
            String folderId = driveService.createFolder(folderName, null);
            module.setDriveFolderId(folderId);
        } catch (IOException e) {
            log.warn("No se pudo crear carpeta en Drive para módulo '{}': {}", request.getName(), e.getMessage());
        }

        QaModule saved = moduleRepository.save(module);
        log.info("Módulo creado: {} [{}]", saved.getName(), saved.getProjectType());
        return toResponse(saved);
    }

    @Override
    public ModuleResponse updateModule(Long id, ModuleRequest request) {
        QaModule module = findModuleOrThrow(id);

        module.setName(request.getName());
        module.setDescription(request.getDescription());
        module.setStatus(request.getStatus());
        module.setCoverage(request.getCoverage() != null ? request.getCoverage() : module.getCoverage());
        module.setAssignee(request.getAssignee());

        return toResponse(moduleRepository.save(module));
    }

    @Override
    public ModuleResponse updateStatus(Long id, ModuleStatusRequest request) {
        QaModule module = findModuleOrThrow(id);
        module.setStatus(request.getStatus());

        log.info("Estado módulo {} actualizado a {}", id, request.getStatus());
        return toResponse(moduleRepository.save(module));
    }

    @Override
    public void deleteModule(Long id) {
        QaModule module = findModuleOrThrow(id);

        // Eliminar archivos de Drive
        module.getFiles().forEach(file -> {
            try {
                driveService.deleteFile(file.getDriveFileId());
            } catch (IOException e) {
                log.warn("No se pudo eliminar archivo Drive {}: {}", file.getDriveFileId(), e.getMessage());
            }
        });

        moduleRepository.delete(module);
        log.info("Módulo {} eliminado", id);
    }

    @Override
    public FileResponse uploadFile(Long moduleId, MultipartFile file, String username) {
        QaModule module = findModuleOrThrow(moduleId);
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        String folderId = module.getDriveFolderId();
        if (folderId == null) {
            try {
                folderId = driveService.createFolder(driveFolderPrefix(module) + "_" + module.getName(), null);
                module.setDriveFolderId(folderId);
                moduleRepository.save(module);
            } catch (IOException e) {
                throw new RuntimeException("No se pudo crear carpeta en Drive: " + e.getMessage());
            }
        }

        try {
            GoogleDriveService.DriveFileResult result = driveService.uploadFile(file, folderId);

            ModuleFile moduleFile = ModuleFile.builder()
                    .originalName(file.getOriginalFilename())
                    .mimeType(file.getContentType())
                    .sizeBytes(result.sizeBytes())
                    .driveFileId(result.fileId())
                    .driveViewUrl(result.viewUrl())
                    .module(module)
                    .uploadedBy(user)
                    .build();

            ModuleFile saved = fileRepository.save(moduleFile);
            log.info("Archivo '{}' subido al módulo {} en Drive", file.getOriginalFilename(), moduleId);
            return toFileResponse(saved);

        } catch (IOException e) {
            throw new RuntimeException("Error al subir archivo a Google Drive: " + e.getMessage());
        }
    }

    @Override
    public void deleteFile(Long moduleId, Long fileId) {
        findModuleOrThrow(moduleId);
        ModuleFile file = fileRepository.findById(fileId)
                .orElseThrow(() -> new ResourceNotFoundException("Archivo no encontrado"));

        try {
            driveService.deleteFile(file.getDriveFileId());
        } catch (IOException e) {
            log.warn("No se pudo eliminar de Drive: {}", e.getMessage());
        }

        fileRepository.delete(file);
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectStats getStats(ProjectType projectType) {
        List<QaModule> modules = moduleRepository.findByProjectTypeOrderByUpdatedAtDesc(projectType);

        Map<ModuleStatus, Long> byStatus = modules.stream()
                .collect(Collectors.groupingBy(QaModule::getStatus, Collectors.counting()));

        double avgCoverage = modules.stream()
                .mapToInt(QaModule::getCoverage)
                .average()
                .orElse(0);

        long totalFiles = modules.stream()
                .mapToLong(m -> m.getFiles().size())
                .sum();

        return ProjectStats.builder()
                .projectType(projectType)
                .total(modules.size())
                .byStatus(byStatus)
                .avgCoverage(Math.round(avgCoverage * 10.0) / 10.0)
                .totalFiles(totalFiles)
                .build();
    }

    // ─── Helpers ────────────────────────────────────────────────────────────

    private QaModule findModuleOrThrow(Long id) {
        return moduleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Módulo no encontrado con id: " + id));
    }

    /** Prefijo de la carpeta en Drive: el proyecto si existe, si no el enum legado. */
    private String driveFolderPrefix(QaModule module) {
        if (module.getProject() != null) return module.getProject().getName();
        if (module.getProjectType() != null) return module.getProjectType().name();
        return "SIN_PROYECTO";
    }

    private ModuleResponse toResponse(QaModule m) {
        return ModuleResponse.builder()
                .id(m.getId())
                .name(m.getName())
                .description(m.getDescription())
                .projectType(m.getProjectType())
                .status(m.getStatus())
                .coverage(m.getCoverage())
                .assignee(m.getAssignee())
                .driveFolderId(m.getDriveFolderId())
                .fileCount(m.getFiles().size())
                .createdBy(m.getCreatedBy() != null ? m.getCreatedBy().getFullName() : null)
                .createdAt(m.getCreatedAt())
                .updatedAt(m.getUpdatedAt())
                .build();
    }

    private ModuleResponse toResponseWithFiles(QaModule m) {
        ModuleResponse r = toResponse(m);
        r.setFiles(m.getFiles().stream().map(this::toFileResponse).collect(Collectors.toList()));
        return r;
    }

    private FileResponse toFileResponse(ModuleFile f) {
        return FileResponse.builder()
                .id(f.getId())
                .originalName(f.getOriginalName())
                .mimeType(f.getMimeType())
                .sizeBytes(f.getSizeBytes())
                .driveFileId(f.getDriveFileId())
                .driveViewUrl(f.getDriveViewUrl())
                .uploadedBy(f.getUploadedBy() != null ? f.getUploadedBy().getFullName() : null)
                .uploadedAt(f.getUploadedAt())
                .build();
    }
}
