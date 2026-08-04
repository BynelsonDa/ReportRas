package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.UserRepository;
import com.royalnet.qareports.service.ExecutionMatchingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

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
    private final UserRepository userRepository;
    private final Clock businessClock;

    @Override
    public boolean tryFulfill(TestRun run) {
        if (run.getUser() == null) return false;

        var assignedTo = userRepository.findByIdForUpdate(run.getUser().getId()).orElse(null);
        if (assignedTo == null) return false;

        LocalDateTime recibido = run.getReceivedAt() != null ? run.getReceivedAt() : LocalDateTime.now(businessClock);
        LocalDate fechaCorrida = recibido.toLocalDate();
        if (occurrenceRepository.existsFulfilledForBusinessDate(
                assignedTo, run.getProject(), fechaCorrida.atStartOfDay(), fechaCorrida.plusDays(1).atStartOfDay())) {
            return false;
        }

        ExecutionOccurrence occurrencia = occurrenceRepository
                .findFirstByAssignedToAndProjectAndStatusInOrderByDueDateAscIdAsc(
                        assignedTo, run.getProject(), java.util.List.of(OccurrenceStatus.SCHEDULED, OccurrenceStatus.OVERDUE))
                .orElse(null);
        if (occurrencia == null) return false;

        occurrencia.setFulfilledByRun(run);
        occurrencia.setFulfilledAt(LocalDateTime.now(businessClock));
        occurrencia.setStatus(fechaCorrida.isAfter(occurrencia.getDueDate()) ? OccurrenceStatus.LATE : OccurrenceStatus.ON_TIME);
        occurrenceRepository.save(occurrencia);
        return true;
    }
}
