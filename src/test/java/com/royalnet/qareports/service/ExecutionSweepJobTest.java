package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import com.royalnet.qareports.repository.NotificationRepository;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class ExecutionSweepJobTest {

    @Autowired private ExecutionSweepJob job;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private UserRepository userRepository;

    private User usuario(String username) {
        return userRepository.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("QA").role(UserRole.QA_ANALYST).active(true).build());
    }

    @Test
    void unaOcurrenciaVencidaPasaAAtrasadaYGeneraUnaNotificacion() {
        User asignado = usuario("sweep1");
        Project p = projectRepository.save(Project.builder().name("P").repoUrl("https://git/sweep1").build());
        ExecutionSchedule s = scheduleRepository.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now().minusDays(2)).build());
        ExecutionOccurrence occ = occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(s).dueDate(LocalDate.now().minusDays(2)).project(p).assignedTo(asignado)
                .status(OccurrenceStatus.SCHEDULED).build());

        job.run();

        ExecutionOccurrence actualizada = occurrenceRepository.findById(occ.getId()).orElseThrow();
        assertThat(actualizada.getStatus()).isEqualTo(OccurrenceStatus.OVERDUE);
        assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado)).isNotEmpty();
    }

    @Test
    void unaOcurrenciaQueVenceHoyRecibeUnSoloRecordatorioAunqueElJobCorraDosVeces() {
        User asignado = usuario("sweep2");
        Project p = projectRepository.save(Project.builder().name("P2").repoUrl("https://git/sweep2").build());
        ExecutionSchedule s = scheduleRepository.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
        occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(s).dueDate(LocalDate.now()).project(p).assignedTo(asignado)
                .status(OccurrenceStatus.SCHEDULED).build());

        job.run();
        job.run();

        assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado)).hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void dosBarridosConcurrentesNoDuplicanRecordatoriosDeHoy() throws Exception {
        User asignado = usuario("sweep-concurrent");
        Project p = projectRepository.save(Project.builder()
                .name("P concurrente").repoUrl("https://git/sweep-concurrent").build());
        List<ExecutionSchedule> schedules = new ArrayList<>();
        List<ExecutionOccurrence> occurrences = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                    .project(p).assignedTo(asignado).title("Regresión " + i).active(false)
                    .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
            schedules.add(schedule);
            occurrences.add(occurrenceRepository.save(ExecutionOccurrence.builder()
                    .schedule(schedule).dueDate(LocalDate.now()).project(p).assignedTo(asignado)
                    .status(OccurrenceStatus.SCHEDULED).build()));
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch inicio = new CountDownLatch(1);
        try {
            Future<?> primero = executor.submit(() -> ejecutarAlLiberar(inicio));
            Future<?> segundo = executor.submit(() -> ejecutarAlLiberar(inicio));
            inicio.countDown();
            primero.get(30, TimeUnit.SECONDS);
            segundo.get(30, TimeUnit.SECONDS);

            assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado))
                    .hasSize(occurrences.size());
        } finally {
            executor.shutdownNow();
            notificationRepository.deleteAll(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado));
            occurrenceRepository.deleteAll(occurrences);
            scheduleRepository.deleteAll(schedules);
            projectRepository.delete(p);
            userRepository.delete(asignado);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void dosBarridosConcurrentesNoDuplicanNotificacionesDeAtraso() throws Exception {
        User asignado = usuario("sweep-overdue-concurrent");
        Project p = projectRepository.save(Project.builder()
                .name("P atraso concurrente").repoUrl("https://git/sweep-overdue-concurrent").build());
        List<ExecutionSchedule> schedules = new ArrayList<>();
        List<ExecutionOccurrence> occurrences = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                    .project(p).assignedTo(asignado).title("Regresión atrasada " + i).active(false)
                    .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now().minusDays(1)).build());
            schedules.add(schedule);
            occurrences.add(occurrenceRepository.save(ExecutionOccurrence.builder()
                    .schedule(schedule).dueDate(LocalDate.now().minusDays(1)).project(p).assignedTo(asignado)
                    .status(OccurrenceStatus.SCHEDULED).build()));
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch inicio = new CountDownLatch(1);
        try {
            Future<?> primero = executor.submit(() -> ejecutarAlLiberar(inicio));
            Future<?> segundo = executor.submit(() -> ejecutarAlLiberar(inicio));
            inicio.countDown();
            primero.get(30, TimeUnit.SECONDS);
            segundo.get(30, TimeUnit.SECONDS);

            assertThat(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado))
                    .hasSize(occurrences.size());
        } finally {
            executor.shutdownNow();
            notificationRepository.deleteAll(notificationRepository.findByRecipientOrderByCreatedAtDesc(asignado));
            occurrenceRepository.deleteAll(occurrences);
            scheduleRepository.deleteAll(schedules);
            projectRepository.delete(p);
            userRepository.delete(asignado);
        }
    }

    private void ejecutarAlLiberar(CountDownLatch inicio) {
        try {
            inicio.await();
            job.run();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
