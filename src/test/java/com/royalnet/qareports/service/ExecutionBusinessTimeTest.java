package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.RunRequest;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.ExecutionOccurrenceRepository;
import com.royalnet.qareports.repository.ExecutionScheduleRepository;
import com.royalnet.qareports.repository.NotificationRepository;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.TestRunRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.timezone=America/Bogota")
@ActiveProfiles("test")
@Import({TestSupport.class, ExecutionBusinessTimeTest.FixedClockConfig.class})
@Transactional
class ExecutionBusinessTimeTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Bogota");
    private static final Instant FIXED_INSTANT = Instant.parse("2030-01-16T02:00:00Z");
    private static final LocalDate BUSINESS_DATE = LocalDate.of(2030, 1, 15);
    private static final LocalDateTime BUSINESS_NOW = LocalDateTime.of(2030, 1, 15, 21, 0);

    @Autowired private Clock businessClock;
    @Autowired private ZoneId businessZoneId;
    @Autowired private ExecutionSweepJob sweepJob;
    @Autowired private OccurrenceMaterializer materializer;
    @Autowired private IngestService ingestService;
    @Autowired private ExecutionScheduleRepository schedules;
    @Autowired private ExecutionOccurrenceRepository occurrences;
    @Autowired private NotificationRepository notifications;
    @Autowired private ProjectRepository projects;
    @Autowired private TestRunRepository runs;
    @Autowired private UserRepository users;

    @Test
    void materializacionYBarridoUsanLaFechaYHoraDelRelojDeNegocio() {
        User qa = usuario("qa-business-time");
        Project project = proyecto("https://git/business-time-sweep");
        ExecutionSchedule schedule = schedules.save(ExecutionSchedule.builder()
                .project(project).assignedTo(qa).title("Ventana negocio")
                .recurrenceType(RecurrenceType.ONCE).startDate(BUSINESS_DATE).active(false).build());

        materializer.extendWindow(schedule);
        ExecutionOccurrence occurrence = occurrences.findByScheduleOrderByDueDateDesc(schedule).get(0);
        assertThat(occurrence.getDueDate()).isEqualTo(BUSINESS_DATE);

        sweepJob.run();

        ExecutionOccurrence swept = occurrences.findById(occurrence.getId()).orElseThrow();
        assertThat(swept.getNotifiedDueAt()).isEqualTo(BUSINESS_NOW);
        assertThat(notifications.findByRecipientOrderByCreatedAtDesc(qa)).hasSize(1);
        assertThat(notifications.findByRecipientOrderByCreatedAtDesc(qa).get(0).getCreatedAt())
                .isEqualTo(BUSINESS_NOW);
    }

    @Test
    void ingestaYMatchingSellanLaHoraLocalDelNegocio() {
        User qa = usuario("qa-business-match");
        Project project = proyecto("https://git/business-time-match");
        ExecutionSchedule schedule = schedules.save(ExecutionSchedule.builder()
                .project(project).assignedTo(qa).title("Match negocio")
                .recurrenceType(RecurrenceType.ONCE).startDate(BUSINESS_DATE).active(false).build());
        ExecutionOccurrence occurrence = occurrences.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(BUSINESS_DATE).project(project).assignedTo(qa)
                .status(OccurrenceStatus.SCHEDULED).build());
        RunRequest request = RunRequest.builder().runId("run-business-time")
                .repoUrl(project.getRepoUrl()).projectName(project.getName()).tests(List.of()).build();

        ingestService.ingestRun(request, qa.getUsername());

        TestRun run = runs.findByProjectAndRunId(project, "run-business-time").orElseThrow();
        ExecutionOccurrence matched = occurrences.findById(occurrence.getId()).orElseThrow();
        assertThat(run.getReceivedAt()).isEqualTo(BUSINESS_NOW);
        assertThat(matched.getFulfilledAt()).isEqualTo(BUSINESS_NOW);
        assertThat(matched.getStatus()).isEqualTo(OccurrenceStatus.ON_TIME);
    }

    @Test
    void zonaConfiguradaAlimentaElRelojYElCron() throws Exception {
        assertThat(businessZoneId).isEqualTo(BUSINESS_ZONE);
        assertThat(businessClock.getZone()).isEqualTo(BUSINESS_ZONE);
        assertThat(LocalDate.now(businessClock)).isEqualTo(BUSINESS_DATE);

        Method run = ExecutionSweepJob.class.getMethod("run");
        assertThat(run.getAnnotation(Scheduled.class).zone())
                .isEqualTo("${app.timezone:America/Bogota}");
    }

    private User usuario(String username) {
        return users.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("QA negocio").role(UserRole.QA_ANALYST).active(true).build());
    }

    private Project proyecto(String repoUrl) {
        return projects.save(Project.builder().name("Proyecto negocio").repoUrl(repoUrl).build());
    }

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedBusinessClock() {
            return Clock.fixed(FIXED_INSTANT, BUSINESS_ZONE);
        }
    }
}
