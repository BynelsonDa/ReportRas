package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.ScheduleRequest;
import com.royalnet.qareports.dto.Dtos.OccurrenceView;
import com.royalnet.qareports.dto.Dtos.ScheduleView;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Notification;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.NotificationType;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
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
    @Autowired private NotificationRepository notifications;

    private Long proyectoId;
    private Long asignadoId;

    private ScheduleRequest.ScheduleRequestBuilder base() {
        Project p = projects.save(Project.builder().name("Proyecto").repoUrl("https://git/svc-" + System.nanoTime()).build());
        User u = users.save(User.builder().username("qa-" + System.nanoTime()).email(System.nanoTime() + "@royalnet.com")
                .password("hash").fullName("QA Asignado").role(UserRole.QA).active(true).build());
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
    void crearUnaProgramacionRechazaUnAsignadoInfraAunqueEsteActivo() {
        User infra = guardarUsuario("infra-asignado-crear", UserRole.INFRA);
        ScheduleRequest req = base().assignedToId(infra.getId())
                .recurrenceType(RecurrenceType.ONCE).build();

        assertThatThrownBy(() -> service.createSchedule(req, "admin"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Solo se pueden asignar usuarios QA");
    }

    @Test
    void actualizarUnaProgramacionRechazaUnAsignadoInfraAunqueEsteActivo() {
        ScheduleRequest original = base().recurrenceType(RecurrenceType.ONCE).build();
        ScheduleView view = service.createSchedule(original, "admin");
        User infra = guardarUsuario("infra-asignado-editar", UserRole.INFRA);
        ScheduleRequest editado = ScheduleRequest.builder()
                .projectId(proyectoId).assignedToId(infra.getId()).title(original.getTitle())
                .recurrenceType(RecurrenceType.ONCE).startDate(original.getStartDate()).build();

        assertThatThrownBy(() -> service.updateSchedule(view.getId(), editado))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Solo se pueden asignar usuarios QA");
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
                .role(UserRole.QA).active(true).build());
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
        notifications.deleteAll();
        service.setActive(vista.getId(), true);

        assertThat(occurrences.findAllById(lunesCancelados))
                .allMatch(o -> o.getStatus() == OccurrenceStatus.CANCELLED);
        List<ExecutionOccurrence> martesProgramados = occurrences
                .findByScheduleAndDueDateGreaterThanEqualAndStatus(
                        schedule, LocalDate.now(), OccurrenceStatus.SCHEDULED);
        assertThat(martesProgramados)
                .isNotEmpty()
                .allMatch(o -> o.getDueDate().getDayOfWeek() == DayOfWeek.TUESDAY);
        Notification reactivada = notifications.findByRecipientOrderByCreatedAtDesc(
                        users.findById(asignadoId).orElseThrow()).stream()
                .filter(n -> n.getType() == NotificationType.EXECUTION_REACTIVATED)
                .findFirst().orElseThrow();
        assertThat(reactivada.getTargetDate())
                .isEqualTo(martesProgramados.stream()
                        .map(ExecutionOccurrence::getDueDate)
                        .min(LocalDate::compareTo).orElseThrow());
    }

    @Test
    void qaSoloVeSusProgramacionesYOcurrenciasMientrasInfraVeTodo() {
        LocalDate fecha = LocalDate.now().plusDays(2);
        Project proyecto = projects.save(Project.builder().name("Aislamiento")
                .repoUrl("https://git/aislamiento-" + System.nanoTime()).build());
        User infra = guardarUsuario("infra-scope", UserRole.INFRA);
        User qaUno = guardarUsuario("qa-uno-scope", UserRole.QA);
        User qaDos = guardarUsuario("qa-dos-scope", UserRole.QA);

        ExecutionSchedule scheduleUno = guardarSchedule(proyecto, qaUno, infra, fecha, "Solo QA uno");
        ExecutionSchedule scheduleDos = guardarSchedule(proyecto, qaDos, infra, fecha, "Solo QA dos");
        occurrences.saveAll(List.of(
                ExecutionOccurrence.builder().schedule(scheduleUno).dueDate(fecha)
                        .project(proyecto).assignedTo(qaUno).status(OccurrenceStatus.SCHEDULED).build(),
                ExecutionOccurrence.builder().schedule(scheduleDos).dueDate(fecha)
                        .project(proyecto).assignedTo(qaDos).status(OccurrenceStatus.SCHEDULED).build()));

        List<ScheduleView> schedulesPropios = service.listSchedules(
                null, qaDos.getId(), qaUno.getUsername(), false);
        assertThat(schedulesPropios).extracting(ScheduleView::getAssignedToId)
                .containsExactly(qaUno.getId());

        List<ScheduleView> schedulesGlobales = service.listSchedules(
                null, null, infra.getUsername(), true);
        assertThat(schedulesGlobales).extracting(ScheduleView::getAssignedToId)
                .containsExactlyInAnyOrder(qaUno.getId(), qaDos.getId());

        List<OccurrenceView> propias = service.listOccurrences(
                fecha, fecha, qaUno.getUsername(), false);
        assertThat(propias).extracting(OccurrenceView::getAssignedToId)
                .containsExactly(qaUno.getId());
        assertThat(propias).extracting(OccurrenceView::getNotes)
                .containsExactly("Solo QA uno");

        List<OccurrenceView> globales = service.listOccurrences(
                fecha, fecha, infra.getUsername(), true);
        assertThat(globales).extracting(OccurrenceView::getAssignedToId)
                .containsExactlyInAnyOrder(qaUno.getId(), qaDos.getId());
    }

    @Test
    void crearScheduleNotificaLaAsignacionConLaPrimeraFechaFutura() {
        LocalDate inicio = LocalDate.now().plusDays(2);
        ScheduleRequest request = base().recurrenceType(RecurrenceType.ONCE).startDate(inicio).build();
        User qa = users.findById(asignadoId).orElseThrow();

        ScheduleView view = service.createSchedule(request, "admin");

        List<Notification> recibidas = notifications.findByRecipientOrderByCreatedAtDesc(qa);
        assertThat(recibidas).extracting(Notification::getType)
                .containsExactly(NotificationType.EXECUTION_ASSIGNED);
        assertThat(recibidas.get(0).getSchedule().getId()).isEqualTo(view.getId());
        assertThat(recibidas.get(0).getTargetDate()).isEqualTo(inicio);
    }

    @Test
    void actualizarNotificaSoloCuandoHayUnCambioReal() {
        LocalDate inicio = LocalDate.now().plusDays(3);
        ScheduleRequest original = base().recurrenceType(RecurrenceType.ONCE)
                .startDate(inicio).notes("Original").build();
        User qa = users.findById(asignadoId).orElseThrow();
        ScheduleView view = service.createSchedule(original, "admin");

        ScheduleRequest actualizado = ScheduleRequest.builder()
                .projectId(proyectoId).assignedToId(asignadoId).title("Regresión actualizada")
                .notes("Nueva observación").recurrenceType(RecurrenceType.ONCE).startDate(inicio).build();
        service.updateSchedule(view.getId(), actualizado);
        service.updateSchedule(view.getId(), actualizado);

        assertThat(notifications.findByRecipientOrderByCreatedAtDesc(qa))
                .extracting(Notification::getType)
                .containsExactlyInAnyOrder(
                        NotificationType.EXECUTION_ASSIGNED,
                        NotificationType.EXECUTION_UPDATED);
    }

    @Test
    void reasignarNotificaAlQaAnteriorYAlNuevoConSusFechasAfectadas() {
        LocalDate fechaAnterior = LocalDate.now().plusDays(2);
        ScheduleRequest original = base().recurrenceType(RecurrenceType.ONCE)
                .startDate(fechaAnterior).build();
        User qaAnterior = users.findById(asignadoId).orElseThrow();
        ScheduleView view = service.createSchedule(original, "admin");
        User qaNuevo = guardarUsuario("qa-nuevo-reasignado", UserRole.QA);
        LocalDate fechaNueva = LocalDate.now().plusDays(5);
        ScheduleRequest reasignado = ScheduleRequest.builder()
                .projectId(proyectoId).assignedToId(qaNuevo.getId()).title(original.getTitle())
                .recurrenceType(RecurrenceType.ONCE).startDate(fechaNueva).build();

        service.updateSchedule(view.getId(), reasignado);

        List<Notification> anteriores = notifications.findByRecipientOrderByCreatedAtDesc(qaAnterior);
        Notification retirada = anteriores.stream()
                .filter(n -> n.getType() == NotificationType.EXECUTION_REMOVED).findFirst().orElseThrow();
        assertThat(retirada.getTargetDate()).isEqualTo(fechaAnterior);

        List<Notification> nuevas = notifications.findByRecipientOrderByCreatedAtDesc(qaNuevo);
        assertThat(nuevas).extracting(Notification::getType)
                .containsExactly(NotificationType.EXECUTION_ASSIGNED);
        assertThat(nuevas.get(0).getTargetDate()).isEqualTo(fechaNueva);
    }

    @Test
    void cancelarYReactivarNotificanUnaSolaVezPorCambioDeEstado() {
        LocalDate inicio = LocalDate.now().plusDays(2);
        ScheduleRequest request = base().recurrenceType(RecurrenceType.ONCE).startDate(inicio).build();
        User qa = users.findById(asignadoId).orElseThrow();
        ScheduleView view = service.createSchedule(request, "admin");
        notifications.deleteAll();

        service.setActive(view.getId(), false);
        service.setActive(view.getId(), false);
        service.setActive(view.getId(), true);
        service.setActive(view.getId(), true);

        List<Notification> recibidas = notifications.findByRecipientOrderByCreatedAtDesc(qa);
        assertThat(recibidas).extracting(Notification::getType)
                .containsExactlyInAnyOrder(
                        NotificationType.EXECUTION_CANCELLED,
                        NotificationType.EXECUTION_REACTIVATED);
        assertThat(recibidas).extracting(Notification::getTargetDate)
                .containsOnly(inicio);
    }

    private User guardarUsuario(String prefijo, UserRole role) {
        long unico = System.nanoTime();
        return users.save(User.builder().username(prefijo + unico).email(prefijo + unico + "@royalnet.com")
                .password("hash").fullName(prefijo).role(role).active(true).build());
    }

    private ExecutionSchedule guardarSchedule(
            Project proyecto, User asignado, User creador, LocalDate fecha, String notas) {
        return scheduleRepository.save(ExecutionSchedule.builder()
                .project(proyecto).assignedTo(asignado).createdBy(creador)
                .title("Regresión " + asignado.getUsername()).notes(notas)
                .recurrenceType(RecurrenceType.ONCE).startDate(fecha).build());
    }
}
