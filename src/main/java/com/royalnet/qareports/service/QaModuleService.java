package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.ProjectType;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface QaModuleService {
    List<ModuleResponse> getModulesByProject(ProjectType projectType, ModuleStatus status);
    List<ModuleOptionResponse> getModuleOptionsByProject(Long projectId);
    ModuleResponse getModuleById(Long id);
    ModuleResponse createModule(ModuleRequest request, String username);
    ModuleResponse updateModule(Long id, ModuleRequest request);
    ModuleResponse updateStatus(Long id, ModuleStatusRequest request);
    void deleteModule(Long id);
    FileResponse uploadFile(Long moduleId, MultipartFile file, String username);
    void deleteFile(Long moduleId, Long fileId);
    ProjectStats getStats(ProjectType projectType);
}
