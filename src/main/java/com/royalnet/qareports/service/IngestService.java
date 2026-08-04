package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.RunRequest;
import com.royalnet.qareports.dto.Dtos.RunTestDto;
import com.royalnet.qareports.dto.Dtos.SyncModulesRequest;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.entity.TestResult;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.ingest.TestIdParser;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.QaModuleRepository;
import com.royalnet.qareports.repository.TestResultRepository;
import com.royalnet.qareports.repository.TestRunRepository;
import com.royalnet.qareports.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class IngestService {

    private final ProjectRepository projectRepository;
    private final QaModuleRepository moduleRepository;
    private final TestRunRepository runRepository;
    private final TestResultRepository resultRepository;
    private final UserRepository userRepository;
    private final ExecutionMatchingService executionMatchingService;
    private final Clock businessClock;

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

    /**
     * Persiste una corrida. Devuelve false si ya estaba (reenvío): el cliente
     * borra igual de su cola. El QA sale del JWT, nunca del cuerpo.
     */
    public boolean ingestRun(RunRequest req, String username) {
        Project project = resolveProject(req.getRepoUrl(), req.getProjectName());

        if (runRepository.findByProjectAndRunId(project, req.getRunId()).isPresent()) {
            log.debug("Corrida {} ya registrada para {}: se ignora el reenvío", req.getRunId(), project.getName());
            return false;
        }

        User user = userRepository.findByUsername(username).orElse(null);

        TestRun run = runRepository.save(TestRun.builder()
                .runId(req.getRunId())
                .project(project)
                .user(user)
                .startedAt(req.getStartedAt())
                .finishedAt(req.getFinishedAt())
                .receivedAt(LocalDateTime.now(businessClock))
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
        List<RunTestDto> tests = req.getTests() != null ? req.getTests() : List.of();
        for (RunTestDto t : tests) {
            String folder = TestIdParser.moduleFolderOf(t.getId());
            QaModule modulo = folder != null ? resolveModule(project, folder) : null;
            if (modulo != null) modulosTocados.add(modulo);

            resultRepository.save(TestResult.builder()
                    .run(run)
                    .module(modulo)
                    .testId(t.getId())
                    .specFile(TestIdParser.specFileOf(t.getId()))
                    .name(t.getName())
                    .status(t.getStatus())
                    .durationMs(t.getDurationMs())
                    .error(t.getError())
                    .flaky(t.getRetry() != null && t.getRetry() > 0)
                    .build());
        }

        modulosTocados.forEach(this::recalculateCoverage);
        return true;
    }

    /**
     * Cobertura = % de pruebas del módulo cuyo ÚLTIMO resultado conocido fue passed.
     * Mide salud de las pruebas; no es "% de flujos del negocio automatizados".
     */
    public int recalculateCoverage(QaModule module) {
        List<TestResult> all = resultRepository.findByModule(module);
        Map<String, TestResult> ultimoPorTest = new HashMap<>();
        for (TestResult r : all) {
            TestResult previo = ultimoPorTest.get(r.getTestId());
            if (previo == null || r.getId() > previo.getId()) ultimoPorTest.put(r.getTestId(), r);
        }
        if (ultimoPorTest.isEmpty()) return module.getCoverage() != null ? module.getCoverage() : 0;

        long pasan = ultimoPorTest.values().stream().filter(r -> "passed".equals(r.getStatus())).count();
        int coverage = (int) Math.round(100.0 * pasan / ultimoPorTest.size());
        module.setCoverage(coverage);
        moduleRepository.save(module);
        return coverage;
    }
}
