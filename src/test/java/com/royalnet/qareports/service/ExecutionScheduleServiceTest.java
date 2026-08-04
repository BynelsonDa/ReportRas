package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.ScheduleRequest;
import com.royalnet.qareports.dto.Dtos.ScheduleView;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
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
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class ExecutionScheduleServiceTest {

    @Autowired private ExecutionScheduleService service;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ExecutionOccurrenceRepository occurrences;
    @Autowired private ProjectRepository projects;
    @Autowired private UserRepository users;

    private Long proyectoId;
    private Long asignadoId;

    private ScheduleRequest.ScheduleRequestBuilder base() {
        Project p = projects.save(Project.builder().name("Proyecto").repoUrl("https://git/svc-" + System.nanoTime()).build());
        User u = users.save(User.builder().username("qa-" + System.nanoTime()).email(System.nanoTime() + "@royalnet.com")
                .password("hash").fullName("QA Asignado").role(UserRole.QA_ANALYST).active(true).build());
        proyectoId = p.getId();
        asignadoId = u.getId();
        return ScheduleRequest.builder().projectId(proyectoId).assignedToId(asignadoId)
                .title("Regresión semanal").startDate(LocalDate.now());
    }

    @Test
    void crearUnaProgramacionSemanalGeneraOcurrenciasFuturas() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of(DayOfWeek.MONDAY)).build();

        ScheduleView vista = service.createSchedule(req, "admin");
        ExecutionSchedule schedule = scheduleRepository.findById(vista.getId()).orElseThrow();

        List<ExecutionOccurrence> generadas = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(
                schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED);

        assertThat(generadas).isNotEmpty();
        assertThat(generadas).allMatch(o -> o.getDueDate().getDayOfWeek() == DayOfWeek.MONDAY);
    }

    @Test
    void semanalSinDiasElegidosEsRechazada() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of()).build();

        assertThatThrownBy(() -> service.createSchedule(req, "admin")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void mensualSinDiaDelMesEsRechazada() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.MONTHLY).build();

        assertThatThrownBy(() -> service.createSchedule(req, "admin")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void pausarUnaProgramacionCancelaSusOcurrenciasFuturasSinBorrarlas() {
        ScheduleRequest req = base().recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of(DayOfWeek.MONDAY)).build();
        ScheduleView vista = service.createSchedule(req, "admin");
        ExecutionSchedule schedule = scheduleRepository.findById(vista.getId()).orElseThrow();

        int antes = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED).size();
        assertThat(antes).isGreaterThan(0);

        ScheduleView actualizada = service.setActive(vista.getId(), false);

        assertThat(actualizada.isActive()).isFalse();
        assertThat(occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED)).isEmpty();
        assertThat(occurrences.findByScheduleOrderByDueDateDesc(schedule)).isNotEmpty();
    }

    @Test
    void reanudarReabreFechasVigentesYRefrescaSusSnapshots() {
        ScheduleRequest inicial = base().recurrenceType(RecurrenceType.WEEKLY)
                .weekdays(Set.of(DayOfWeek.MONDAY)).build();
        ScheduleView vista = service.createSchedule(inicial, "admin");
        ExecutionSchedule schedule = scheduleRepository.findById(vista.getId()).orElseThrow();
        ExecutionOccurrence cancelable = occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(
                schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED).get(0);

        service.setActive(vista.getId(), false);
        Project nuevoProyecto = projects.save(Project.builder().name("Proyecto nuevo")
                .repoUrl("https://git/svc-reactivar-" + System.nanoTime()).build());
        User nuevoAsignado = users.save(User.builder().username("qa-reactivar-" + System.nanoTime())
                .email(System.nanoTime() + "@royalnet.com").password("hash").fullName("QA Nuevo")
                .role(UserRole.QA_ANALYST).active(true).build());
        ScheduleRequest editado = ScheduleRequest.builder()
                .projectId(nuevoProyecto.getId()).assignedToId(nuevoAsignado.getId())
                .title("Regresión editada").recurrenceType(RecurrenceType.WEEKLY)
                .weekdays(Set.of(DayOfWeek.MONDAY)).startDate(LocalDate.now()).build();
        service.updateSchedule(vista.getId(), editado);

        service.setActive(vista.getId(), true);

        ExecutionOccurrence reabierta = occurrences.findById(cancelable.getId()).orElseThrow();
        assertThat(reabierta.getStatus()).isEqualTo(OccurrenceStatus.SCHEDULED);
        assertThat(reabierta.getProject().getId()).isEqualTo(nuevoProyecto.getId());
        assertThat(reabierta.getAssignedTo().getId()).isEqualTo(nuevoAsignado.getId());
    }

    @Test
    void reanudarRetieneFechasCanceladasObsoletasYMaterializaLasNuevas() {
        ScheduleRequest inicial = base().recurrenceType(RecurrenceType.WEEKLY)
                .weekdays(Set.of(DayOfWeek.MONDAY)).build();
        ScheduleView vista = service.createSchedule(inicial, "admin");
        ExecutionSchedule schedule = scheduleRepository.findById(vista.getId()).orElseThrow();
        service.setActive(vista.getId(), false);
        List<Long> lunesCancelados = occurrences.findByScheduleOrderByDueDateDesc(schedule).stream()
                .filter(o -> o.getStatus() == OccurrenceStatus.CANCELLED)
                .map(ExecutionOccurrence::getId)
                .toList();

        ScheduleRequest editado = ScheduleRequest.builder()
                .projectId(proyectoId).assignedToId(asignadoId).title("Regresión martes")
                .recurrenceType(RecurrenceType.WEEKLY).weekdays(Set.of(DayOfWeek.TUESDAY))
                .startDate(LocalDate.now()).build();
        service.updateSchedule(vista.getId(), editado);
        service.setActive(vista.getId(), true);

        assertThat(occurrences.findAllById(lunesCancelados))
                .allMatch(o -> o.getStatus() == OccurrenceStatus.CANCELLED);
        assertThat(occurrences.findByScheduleAndDueDateGreaterThanEqualAndStatus(
                schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED))
                .isNotEmpty()
                .allMatch(o -> o.getDueDate().getDayOfWeek() == DayOfWeek.TUESDAY);
    }
}
