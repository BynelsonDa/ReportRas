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
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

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
}
