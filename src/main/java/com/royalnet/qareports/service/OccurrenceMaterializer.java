package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Convierte un ExecutionSchedule en filas ExecutionOccurrence dentro de una
 * ventana móvil. Idempotente: nunca duplica una fecha ya generada (la unique
 * constraint schedule_id+due_date es el respaldo si esto fallara).
 */
@Component
@RequiredArgsConstructor
@Transactional
public class OccurrenceMaterializer {

    public static final int WINDOW_DAYS = 90;

    private final ExecutionOccurrenceRepository occurrenceRepository;

    public void extendWindow(ExecutionSchedule schedule) {
        LocalDate hoy = LocalDate.now();
        List<LocalDate> fechas = OccurrenceGenerator.datesInRange(schedule, hoy, hoy.plusDays(WINDOW_DAYS));
        for (LocalDate fecha : fechas) {
            if (occurrenceRepository.existsByScheduleAndDueDate(schedule, fecha)) continue;
            occurrenceRepository.save(ExecutionOccurrence.builder()
                    .schedule(schedule)
                    .dueDate(fecha)
                    .project(schedule.getProject())
                    .module(schedule.getModule())
                    .assignedTo(schedule.getAssignedTo())
                    .status(OccurrenceStatus.SCHEDULED)
                    .build());
        }
    }

    public void regenerateFuture(ExecutionSchedule schedule) {
        LocalDate hoy = LocalDate.now();
        List<ExecutionOccurrence> futurasPendientes = occurrenceRepository
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, hoy, OccurrenceStatus.SCHEDULED);
        occurrenceRepository.deleteAll(futurasPendientes);
        extendWindow(schedule);
    }
}
