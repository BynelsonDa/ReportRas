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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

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
}
