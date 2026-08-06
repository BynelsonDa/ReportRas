package com.royalnet.qareports.service;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.OccurrenceStatus;
import com.royalnet.qareports.enums.NotificationType;
import com.royalnet.qareports.enums.RecurrenceType;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class NotificationServiceTest {

    @Autowired private NotificationService notificationService;
    @Autowired private ExecutionOccurrenceRepository occurrenceRepository;
    @Autowired private ExecutionScheduleRepository scheduleRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private UserRepository userRepository;

    private ExecutionOccurrence crearOcurrencia(User asignado, User creador) {
        Project p = projectRepository.save(Project.builder().name("P").repoUrl("https://git/notif-" + System.nanoTime()).build());
        ExecutionSchedule s = scheduleRepository.save(ExecutionSchedule.builder()
                .project(p).assignedTo(asignado).createdBy(creador).title("Regresión")
                .recurrenceType(RecurrenceType.ONCE).startDate(LocalDate.now()).build());
        return occurrenceRepository.save(ExecutionOccurrence.builder()
                .schedule(s).dueDate(LocalDate.now()).project(p).assignedTo(asignado)
                .status(OccurrenceStatus.SCHEDULED).build());
    }

    private User crearUsuario(String username, UserRole rol) {
        return userRepository.save(User.builder().username(username).email(username + "@royalnet.com")
                .password("hash").fullName("Persona " + username).role(rol).active(true).build());
    }

    @Test
    void marcarLeidaSoloAfectaALasPropias() {
        User pepito = crearUsuario("pepito-n1", UserRole.QA);
        User otro = crearUsuario("otro-n1", UserRole.QA);

        ExecutionOccurrence occ = crearOcurrencia(pepito, pepito);
        notificationService.notifyDueToday(occ);

        assertThat(notificationService.listMine("otro-n1", false)).isEmpty();

        List<NotificationView> dePepito = notificationService.listMine("pepito-n1", false);
        assertThat(dePepito).hasSize(1);
        assertThat(dePepito.get(0).isRead()).isFalse();
        assertThat(dePepito.get(0).getDueDate()).isEqualTo(occ.getDueDate());
        assertThat(dePepito.get(0).getScheduleId()).isEqualTo(occ.getSchedule().getId());
        assertThat(dePepito.get(0).getTargetDate()).isEqualTo(occ.getDueDate());

        assertThatThrownBy(() -> notificationService.markRead(dePepito.get(0).getId(), "otro-n1"))
                .isInstanceOf(ResourceNotFoundException.class);

        notificationService.markRead(dePepito.get(0).getId(), "pepito-n1");
        assertThat(notificationService.listMine("pepito-n1", true)).isEmpty();
    }

    @Test
    void notifyAssignedIncluyeElDestinoDelCalendario() {
        User infra = crearUsuario("infra-assigned", UserRole.INFRA);
        User qa = crearUsuario("qa-assigned", UserRole.QA);
        ExecutionSchedule schedule = crearOcurrencia(qa, infra).getSchedule();
        LocalDate targetDate = LocalDate.now().plusDays(3);

        notificationService.notifyAssigned(schedule, targetDate);

        NotificationView view = notificationService.listMine(qa.getUsername(), false).get(0);
        assertThat(view.getType()).isEqualTo(NotificationType.EXECUTION_ASSIGNED);
        assertThat(view.getScheduleId()).isEqualTo(schedule.getId());
        assertThat(view.getTargetDate()).isEqualTo(targetDate);
        assertThat(view.isRead()).isFalse();
    }

    @Test
    void notifyOverdueAvisaAlAsignadoYAQuienCreoElSchedule() {
        User creador = crearUsuario("infra-n1", UserRole.INFRA);
        User asignado = crearUsuario("qa-n1", UserRole.QA);

        ExecutionOccurrence occ = crearOcurrencia(asignado, creador);
        occ.setStatus(OccurrenceStatus.OVERDUE);
        occurrenceRepository.save(occ);

        notificationService.notifyOverdue(occ);

        assertThat(notificationService.listMine("qa-n1", false)).hasSize(1);
        assertThat(notificationService.listMine("infra-n1", false)).hasSize(1);
    }

    @Test
    void notifyOverdueNoDuplicaCuandoElCreadorEsElMismoAsignado() {
        User pepito = crearUsuario("pepito-n2", UserRole.QA);

        ExecutionOccurrence occ = crearOcurrencia(pepito, pepito);
        notificationService.notifyOverdue(occ);

        assertThat(notificationService.listMine("pepito-n2", false)).hasSize(1);
    }
}
