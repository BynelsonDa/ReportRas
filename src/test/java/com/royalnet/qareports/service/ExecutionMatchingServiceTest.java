package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.RunRequest;
import com.royalnet.qareports.dto.Dtos.ScheduleRequest;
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
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.TestRunRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
class ExecutionMatchingServiceTest {

    @Autowired private ExecutionScheduleService scheduleService;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private TestRunRepository runRepository;
    @Autowired private IngestService ingestService;
    @Autowired private ExecutionMatchingService matchingService;

    private User crearUsuario(String username) {
        return userRepository.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("QA " + username).role(UserRole.QA_ANALYST).active(true).build());
    }

    private RunRequest run(String repoUrl, String runId) {
        return RunRequest.builder().runId(runId).repoUrl(repoUrl).projectName("Proyecto")
                .mode("conjunto").total(1).passed(1).failed(0).skipped(0).durationMs(100L)
                .discardedByQa(false).tests(List.of()).build();
    }

    @Test
    void unaCorridaElMismoDiaQueVenceQuedaATiempo() {
        User pepito = crearUsuario("pepito-match1");
        Project proyecto = projectRepository.save(Project.builder().name("P").repoUrl("https://git/match1").build());

        scheduleService.createSchedule(ScheduleRequest.builder()
                .projectId(proyecto.getId()).assignedToId(pepito.getId()).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build(), "admin");

        ingestService.ingestRun(run("https://git/match1", "run-match-1"), "pepito-match1");

        ExecutionSchedule schedule = scheduleRepository.findAll().stream()
                .filter(s -> s.getAssignedTo().getId().equals(pepito.getId())).findFirst().orElseThrow();
        ExecutionOccurrence occurrencia = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule).get(0);

        assertThat(occurrencia.getStatus()).isEqualTo(OccurrenceStatus.ON_TIME);
        assertThat(occurrencia.getFulfilledByRun()).isNotNull();
    }

    @Test
    void unaCorridaSinUsuarioReconocidoNoEmparejaNada() {
        Project proyecto = projectRepository.save(Project.builder().name("P2").repoUrl("https://git/match2").build());
        User pepito = crearUsuario("pepito-match2");

        scheduleService.createSchedule(ScheduleRequest.builder()
                .projectId(proyecto.getId()).assignedToId(pepito.getId()).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build(), "admin");

        // "inexistente" no está en la base: IngestService guarda user=null en ese caso.
        ingestService.ingestRun(run("https://git/match2", "run-match-2"), "inexistente");

        ExecutionSchedule schedule = scheduleRepository.findAll().stream()
                .filter(s -> s.getAssignedTo().getId().equals(pepito.getId())).findFirst().orElseThrow();
        ExecutionOccurrence occurrencia = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule).get(0);

        assertThat(occurrencia.getStatus()).isEqualTo(OccurrenceStatus.SCHEDULED);
        assertThat(occurrencia.getFulfilledByRun()).isNull();
    }

    @Test
    void unaCorridaDespuesDelVencimientoQuedaAtrasada() {
        User pepito = crearUsuario("pepito-match3");
        Project proyecto = projectRepository.save(Project.builder().name("P3").repoUrl("https://git/match3").build());

        // Se crea directo la ocurrencia ya OVERDUE (como la dejaría el barrido
        // diario) en vez de pasar por el generador, para no depender de la fecha real.
        ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                .project(proyecto).assignedTo(pepito).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now().minusDays(1)).build());
        occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(LocalDate.now().minusDays(1))
                .project(proyecto).assignedTo(pepito).status(OccurrenceStatus.OVERDUE).build());

        ingestService.ingestRun(run("https://git/match3", "run-match-3"), "pepito-match3");

        ExecutionOccurrence occurrencia = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule).get(0);
        assertThat(occurrencia.getStatus()).isEqualTo(OccurrenceStatus.LATE);
    }

    @Test
    void dosCorridasDelMismoUsuarioProyectoYDiaSoloCierranLaMasAntigua() {
        User pepito = crearUsuario("pepito-match-dia");
        Project proyecto = projectRepository.save(Project.builder()
                .name("P mismo día").repoUrl("https://git/match-dia").build());
        ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                .project(proyecto).assignedTo(pepito).title("Regresión diaria")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
        ExecutionOccurrence masAntigua = occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(LocalDate.now().minusDays(1))
                .project(proyecto).assignedTo(pepito).status(OccurrenceStatus.OVERDUE).build());
        ExecutionOccurrence siguiente = occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(LocalDate.now())
                .project(proyecto).assignedTo(pepito).status(OccurrenceStatus.SCHEDULED).build());

        ingestService.ingestRun(run("https://git/match-dia", "run-match-dia-1"), "pepito-match-dia");
        ingestService.ingestRun(run("https://git/match-dia", "run-match-dia-2"), "pepito-match-dia");

        List<ExecutionOccurrence> recargadas = occurrenceRepository.findByScheduleOrderByDueDateDesc(schedule);
        assertThat(recargadas).filteredOn(o -> o.getFulfilledByRun() != null).hasSize(1);
        assertThat(occurrenceRepository.findById(masAntigua.getId()).orElseThrow().getStatus())
                .isEqualTo(OccurrenceStatus.LATE);
        assertThat(occurrenceRepository.findById(siguiente.getId()).orElseThrow().getStatus())
                .isEqualTo(OccurrenceStatus.SCHEDULED);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void dosIntentosConcurrentesReportanUnSoloMatchSinSobrescribirlo() throws Exception {
        User pepito = crearUsuario("pepito-match-concurrente");
        Project proyecto = projectRepository.save(Project.builder()
                .name("P concurrente").repoUrl("https://git/match-concurrente").build());
        ExecutionSchedule schedule = scheduleRepository.save(ExecutionSchedule.builder()
                .project(proyecto).assignedTo(pepito).title("Regresión concurrente")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
        ExecutionOccurrence masAntigua = occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(LocalDate.now().minusDays(1))
                .project(proyecto).assignedTo(pepito).status(OccurrenceStatus.OVERDUE).build());
        ExecutionOccurrence siguiente = occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(schedule).dueDate(LocalDate.now())
                .project(proyecto).assignedTo(pepito).status(OccurrenceStatus.SCHEDULED).build());
        LocalDateTime recibido = LocalDateTime.now();
        TestRun primera = runRepository.save(TestRun.builder().runId("run-match-concurrente-1")
                .project(proyecto).user(pepito).receivedAt(recibido).build());
        TestRun segunda = runRepository.save(TestRun.builder().runId("run-match-concurrente-2")
                .project(proyecto).user(pepito).receivedAt(recibido.plusNanos(1)).build());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch inicio = new CountDownLatch(1);
        try {
            Future<Boolean> primero = executor.submit(() -> intentarAlLiberar(inicio, primera));
            Future<Boolean> segundo = executor.submit(() -> intentarAlLiberar(inicio, segunda));
            inicio.countDown();

            assertThat(List.of(primero.get(30, TimeUnit.SECONDS), segundo.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(occurrenceRepository.findById(masAntigua.getId()).orElseThrow().getFulfilledByRun()).isNotNull();
            assertThat(occurrenceRepository.findById(siguiente.getId()).orElseThrow().getStatus())
                    .isEqualTo(OccurrenceStatus.SCHEDULED);
        } finally {
            executor.shutdownNow();
            occurrenceRepository.deleteAllById(List.of(masAntigua.getId(), siguiente.getId()));
            scheduleRepository.deleteById(schedule.getId());
            runRepository.deleteAllById(List.of(primera.getId(), segunda.getId()));
            projectRepository.deleteById(proyecto.getId());
            userRepository.deleteById(pepito.getId());
        }
    }

    private boolean intentarAlLiberar(CountDownLatch inicio, TestRun run) {
        try {
            inicio.await();
            return matchingService.tryFulfill(run);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
