package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Barrido diario: extiende la ventana de ocurrencias, marca como atrasadas las
 * que vencieron sin ejecutarse, y recuerda las que vencen hoy. Corre a las
 * 00:05 en la zona de negocio configurable (Bogotá por defecto), después de
 * medianoche para que "ayer" ya haya cerrado.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ExecutionSweepJob {

    private final ExecutionScheduleRepository scheduleRepository;
    private final ExecutionOccurrenceRepository occurrenceRepository;
    private final OccurrenceMaterializer materializer;
    private final NotificationService notificationService;
    private final Clock businessClock;

    @Scheduled(cron = "0 5 0 * * *", zone = "${app.timezone:America/Bogota}")
    @Transactional
    public void run() {
        LocalDate hoy = LocalDate.now(businessClock);

        for (ExecutionSchedule schedule : scheduleRepository.findByActiveTrue()) {
            materializer.extendWindow(schedule);
        }

        List<ExecutionOccurrence> atrasadas = occurrenceRepository
                .findByDueDateBeforeAndStatus(hoy, OccurrenceStatus.SCHEDULED);
        for (ExecutionOccurrence occ : atrasadas) {
            occ.setStatus(OccurrenceStatus.OVERDUE);
            occ.setNotifiedOverdueAt(LocalDateTime.now(businessClock));
            occurrenceRepository.save(occ);
            notificationService.notifyOverdue(occ);
        }
        log.info("Barrido de ejecuciones: {} pasaron a atrasadas", atrasadas.size());

        List<ExecutionOccurrence> hoyPendientes = occurrenceRepository
                .findByDueDateAndStatus(hoy, OccurrenceStatus.SCHEDULED);
        int recordatoriosEnviados = 0;
        for (ExecutionOccurrence occ : hoyPendientes) {
            if (occ.getNotifiedDueAt() != null) continue;
            occ.setNotifiedDueAt(LocalDateTime.now(businessClock));
            occurrenceRepository.save(occ);
            notificationService.notifyDueToday(occ);
            recordatoriosEnviados++;
        }
        log.info("Barrido de ejecuciones: {} recordatorios de hoy enviados", recordatoriosEnviados);
    }
}
