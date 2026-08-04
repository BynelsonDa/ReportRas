package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
    private final ExecutionScheduleRepository scheduleRepository;
    private final Clock businessClock;

    public void extendWindow(ExecutionSchedule schedule) {
        extendWindowLocked(lockSchedule(schedule));
    }

    private void extendWindowLocked(ExecutionSchedule schedule) {
        LocalDate hoy = LocalDate.now(businessClock);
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
        schedule = lockSchedule(schedule);
        LocalDate hoy = LocalDate.now(businessClock);
        List<ExecutionOccurrence> futurasPendientes = occurrenceRepository
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, hoy, OccurrenceStatus.SCHEDULED);
        occurrenceRepository.deleteAll(futurasPendientes);
        extendWindowLocked(schedule);
    }

    public void reactivateFuture(ExecutionSchedule schedule) {
        ExecutionSchedule lockedSchedule = lockSchedule(schedule);
        LocalDate hoy = LocalDate.now(businessClock);
        Set<LocalDate> fechasVigentes = new HashSet<>(OccurrenceGenerator.datesInRange(
                lockedSchedule, hoy, hoy.plusDays(WINDOW_DAYS)));
        List<ExecutionOccurrence> canceladas = occurrenceRepository
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(lockedSchedule, hoy, OccurrenceStatus.CANCELLED);

        canceladas.stream()
                .filter(occurrence -> fechasVigentes.contains(occurrence.getDueDate()))
                .forEach(occurrence -> {
                    occurrence.setProject(lockedSchedule.getProject());
                    occurrence.setModule(lockedSchedule.getModule());
                    occurrence.setAssignedTo(lockedSchedule.getAssignedTo());
                    occurrence.setStatus(OccurrenceStatus.SCHEDULED);
                    occurrence.setFulfilledByRun(null);
                    occurrence.setFulfilledAt(null);
                    occurrence.setNotifiedDueAt(null);
                    occurrence.setNotifiedOverdueAt(null);
                });
        occurrenceRepository.saveAll(canceladas.stream()
                .filter(occurrence -> occurrence.getStatus() == OccurrenceStatus.SCHEDULED)
                .toList());
        extendWindowLocked(lockedSchedule);
    }

    private ExecutionSchedule lockSchedule(ExecutionSchedule schedule) {
        if (schedule.getId() == null) {
            return schedule;
        }
        return scheduleRepository.findByIdForUpdate(schedule.getId())
                .orElseThrow(() -> new IllegalStateException("Programación no encontrada: " + schedule.getId()));
    }
}
