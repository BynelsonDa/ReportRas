package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.entity.TestResult;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.TestResultRepository;
import com.royalnet.qareports.repository.TestRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Lectura de corridas para el panel del líder. Separado de IngestService a
 * propósito: uno escribe y el otro lee, y no comparten nada más que las tablas.
 */
@Service
@RequiredArgsConstructor
public class RunQueryService {

    /** Sin tope, un size=100000 obliga a materializar la tabla entera: los 512 MB de Render no lo toleran. */
    public static final int MAX_PAGE_SIZE = 100;
    public static final int DEFAULT_PAGE_SIZE = 20;

    private final TestRunRepository runRepository;
    private final TestResultRepository resultRepository;

    @Transactional(readOnly = true)
    public RunPage listRuns(Long projectId, int page, int size) {
        // Se ordena por receivedAt y no por finishedAt: la cola offline de RunQA
        // puede entregar hoy una corrida de ayer, y ordenar por cuándo se ejecutó
        // la enterraría en medio de la lista.
        PageRequest request = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "receivedAt"));

        Page<TestRun> resultado = projectId != null
                ? runRepository.findByProjectId(projectId, request)
                : runRepository.findAllBy(request);

        return RunPage.builder()
                .content(resultado.getContent().stream().map(this::toSummary).toList())
                .page(resultado.getNumber())
                .size(resultado.getSize())
                .totalElements(resultado.getTotalElements())
                .totalPages(resultado.getTotalPages())
                .build();
    }

    @Transactional(readOnly = true)
    public RunDetail getRun(Long id) {
        TestRun run = runRepository.findWithProjectAndUserById(id)
                .orElseThrow(() -> new ResourceNotFoundException("No existe la corrida " + id));

        List<RunResultDto> results = resultRepository.findByRunOrderByIdAsc(run)
                .stream().map(this::toResultDto).toList();

        return RunDetail.builder()
                .id(run.getId())
                .runId(run.getRunId())
                .project(toProjectRef(run))
                .user(toUserRef(run))
                .mode(run.getMode())
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .receivedAt(run.getReceivedAt())
                .durationMs(run.getDurationMs())
                .total(run.getTotal())
                .passed(run.getPassed())
                .failed(run.getFailed())
                .skipped(run.getSkipped())
                .discardedByQa(run.isDiscardedByQa())
                .results(results)
                .build();
    }

    private RunSummary toSummary(TestRun run) {
        return RunSummary.builder()
                .id(run.getId())
                .runId(run.getRunId())
                .project(toProjectRef(run))
                .user(toUserRef(run))
                .mode(run.getMode())
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .receivedAt(run.getReceivedAt())
                .durationMs(run.getDurationMs())
                .total(run.getTotal())
                .passed(run.getPassed())
                .failed(run.getFailed())
                .skipped(run.getSkipped())
                .discardedByQa(run.isDiscardedByQa())
                .build();
    }

    private RunProjectRef toProjectRef(TestRun run) {
        return RunProjectRef.builder()
                .id(run.getProject().getId())
                .name(run.getProject().getName())
                .repoUrl(run.getProject().getRepoUrl())
                .build();
    }

    /** Null cuando la corrida quedó huérfana: IngestService la guarda igual. */
    private RunUserRef toUserRef(TestRun run) {
        if (run.getUser() == null) return null;
        return RunUserRef.builder()
                .username(run.getUser().getUsername())
                .fullName(run.getUser().getFullName())
                .build();
    }

    private RunResultDto toResultDto(TestResult result) {
        RunModuleRef module = result.getModule() == null ? null
                : RunModuleRef.builder()
                        .id(result.getModule().getId())
                        .name(result.getModule().getName())
                        .build();

        return RunResultDto.builder()
                .id(result.getId())
                .testId(result.getTestId())
                .name(result.getName())
                .specFile(result.getSpecFile())
                .module(module)
                .status(result.getStatus())
                .durationMs(result.getDurationMs())
                .flaky(result.isFlaky())
                .error(result.getError())
                .build();
    }
}
