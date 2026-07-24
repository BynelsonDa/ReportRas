package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.SyncModulesRequest;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.QaModuleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class IngestService {

    private final ProjectRepository projectRepository;
    private final QaModuleRepository moduleRepository;

    /** El repo es la fuente de verdad: si no conocemos el proyecto, se crea. */
    public Project resolveProject(String repoUrl, String projectName) {
        return projectRepository.findByRepoUrl(repoUrl)
                .orElseGet(() -> projectRepository.save(Project.builder()
                        .name(projectName != null && !projectName.isBlank() ? projectName : repoUrl)
                        .repoUrl(repoUrl)
                        .build()));
    }

    /** Crea los módulos que falten. No borra los que dejen de aparecer: se llevarían assignee, estado e historial. */
    public Project syncModules(SyncModulesRequest req) {
        Project project = resolveProject(req.getRepoUrl(), req.getProjectName());
        List<String> names = req.getModules() != null ? req.getModules() : List.of();

        for (String name : names) {
            if (name == null || name.isBlank()) continue;
            resolveModule(project, name.trim());
        }
        return project;
    }

    /** Devuelve el módulo del proyecto, creándolo si es la primera vez que aparece. */
    public QaModule resolveModule(Project project, String name) {
        return moduleRepository.findByProjectAndName(project, name)
                .orElseGet(() -> {
                    log.info("Módulo nuevo detectado desde el repo: {} / {}", project.getName(), name);
                    return moduleRepository.save(QaModule.builder()
                            .project(project)
                            .name(name)
                            .status(ModuleStatus.NOT_STARTED)
                            .coverage(0)
                            .build());
                });
    }
}
