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
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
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
class OccurrenceMaterializerTest {

    @Autowired private OccurrenceMaterializer materializer;
    @Autowired private ExecutionScheduleRepository schedules;
    @Autowired private ExecutionOccurrenceRepository occurrences;
    @Autowired private ProjectRepository projects;
    @Autowired private UserRepository users;
    @Autowired private Clock businessClock;

    private ExecutionSchedule crearSchedule() {
        Project p = projects.save(Project.builder().name("Proyecto X").repoUrl("https://git/mat-" + System.nanoTime()).build());
        User asignado = users.save(User.builder().username("qa-" + System.nanoTime()).email(System.nanoTime() + "@royalnet.com")
                .password("hash").fullName("QA Uno").role(UserRole.QA_ANALYST).build());

        return schedules.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).title("Regresión")
                .recurrenceType(RecurrenceType.WEEKLY)
                .weekdays(Set.of(DayOfWeek.MONDAY))
                .startDate(LocalDate.now())
                .build());
    }

    @Test
    void generaOcurrenciasDentroDeLaVentanaYNoLasDuplicaAlLlamarDosVeces() {
        ExecutionSchedule s = crearSchedule();

        materializer.extendWindow(s);
        int primeraVez = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(s, LocalDate.now(), OccurrenceStatus.SCHEDULED).size();
        assertThat(primeraVez).isGreaterThan(0);

        materializer.extendWindow(s);
        int segundaVez = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(s, LocalDate.now(), OccurrenceStatus.SCHEDULED).size();
        assertThat(segundaVez).isEqualTo(primeraVez);
    }

    @Test
    void regenerarFuturoConservaLasOcurrenciasYaCumplidas() {
        ExecutionSchedule s = crearSchedule();
        materializer.extendWindow(s);

        ExecutionOccurrence unaFutura = occurrences
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(s, LocalDate.now(), OccurrenceStatus.SCHEDULED).get(0);
        unaFutura.setStatus(OccurrenceStatus.ON_TIME);
        occurrences.save(unaFutura);

        materializer.regenerateFuture(s);

        var recargada = occurrences.findById(unaFutura.getId());
        assertThat(recargada).isPresent();
        assertThat(recargada.get().getStatus()).isEqualTo(OccurrenceStatus.ON_TIME);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void dosMaterializacionesConcurrentesNoChocanNiDuplicanFechas() throws Exception {
        ExecutionSchedule schedule = crearSchedule();
        LocalDate hoy = LocalDate.now(businessClock);
        int fechasEsperadas = OccurrenceGenerator.datesInRange(
                schedule, hoy, hoy.plusDays(OccurrenceMaterializer.WINDOW_DAYS)).size();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch inicio = new CountDownLatch(1);

        try {
            Future<?> primera = executor.submit(() -> extenderAlLiberar(inicio, schedule));
            Future<?> segunda = executor.submit(() -> extenderAlLiberar(inicio, schedule));
            inicio.countDown();
            primera.get(30, TimeUnit.SECONDS);
            segunda.get(30, TimeUnit.SECONDS);

            assertThat(occurrences.findByScheduleOrderByDueDateDesc(schedule)).hasSize(fechasEsperadas);
        } finally {
            executor.shutdownNow();
            List<ExecutionOccurrence> generadas = occurrences.findByScheduleOrderByDueDateDesc(schedule);
            occurrences.deleteAll(generadas);
            schedules.deleteById(schedule.getId());
            projects.deleteById(schedule.getProject().getId());
            users.deleteById(schedule.getAssignedTo().getId());
        }
    }

    private void extenderAlLiberar(CountDownLatch inicio, ExecutionSchedule schedule) {
        try {
            inicio.await();
            materializer.extendWindow(schedule);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
