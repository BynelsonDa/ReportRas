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
