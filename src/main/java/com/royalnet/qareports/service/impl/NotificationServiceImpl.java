package com.royalnet.qareports.service.impl;

import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.Notification;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.NotificationType;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.NotificationRepository;
import com.royalnet.qareports.repository.UserRepository;
import com.royalnet.qareports.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final Clock businessClock;

    @Override
    public void notifyAssigned(ExecutionSchedule schedule, LocalDate targetDate) {
        crear(schedule.getAssignedTo(), NotificationType.EXECUTION_ASSIGNED,
                "Nueva ejecución asignada",
                "Te asignaron \"" + schedule.getTitle() + "\" para el " + targetDate + ".",
                schedule, null, targetDate);
    }

    @Override
    public void notifyUpdated(ExecutionSchedule schedule, LocalDate targetDate) {
        crear(schedule.getAssignedTo(), NotificationType.EXECUTION_UPDATED,
                "Asignación actualizada",
                "Se actualizó \"" + schedule.getTitle() + "\". Próxima fecha: " + targetDate + ".",
                schedule, null, targetDate);
    }

    @Override
    public void notifyRemoved(ExecutionSchedule schedule, User previousAssignee, LocalDate targetDate) {
        crear(previousAssignee, NotificationType.EXECUTION_REMOVED,
                "Asignación retirada",
                "Ya no tenés asignada \"" + schedule.getTitle() + "\".",
                schedule, null, targetDate);
    }

    @Override
    public void notifyCancelled(ExecutionSchedule schedule, LocalDate targetDate) {
        crear(schedule.getAssignedTo(), NotificationType.EXECUTION_CANCELLED,
                "Asignación cancelada",
                "Se canceló \"" + schedule.getTitle() + "\".",
                schedule, null, targetDate);
    }

    @Override
    public void notifyReactivated(ExecutionSchedule schedule, LocalDate targetDate) {
        crear(schedule.getAssignedTo(), NotificationType.EXECUTION_REACTIVATED,
                "Asignación reactivada",
                "Se reactivó \"" + schedule.getTitle() + "\". Próxima fecha: " + targetDate + ".",
                schedule, null, targetDate);
    }

    @Override
    public void notifyDueToday(ExecutionOccurrence occurrence) {
        crear(occurrence.getAssignedTo(), NotificationType.EXECUTION_DUE_TODAY,
                "Ejecución programada para hoy",
                "Te toca ejecutar \"" + occurrence.getSchedule().getTitle() + "\" en " + occurrence.getProject().getName() + ".",
                occurrence.getSchedule(), occurrence, occurrence.getDueDate());
    }

    @Override
    public void notifyOverdue(ExecutionOccurrence occurrence) {
        String mensaje = "\"" + occurrence.getSchedule().getTitle() + "\" en " + occurrence.getProject().getName()
                + " venció el " + occurrence.getDueDate() + " y todavía no se ejecutó.";
        crear(occurrence.getAssignedTo(), NotificationType.EXECUTION_OVERDUE, "Ejecución atrasada", mensaje,
                occurrence.getSchedule(), occurrence, occurrence.getDueDate());

        User creador = occurrence.getSchedule().getCreatedBy();
        if (creador != null && !creador.getId().equals(occurrence.getAssignedTo().getId())) {
            crear(creador, NotificationType.EXECUTION_OVERDUE, "Ejecución atrasada", mensaje,
                    occurrence.getSchedule(), occurrence, occurrence.getDueDate());
        }
    }

    private void crear(
            User destinatario,
            NotificationType tipo,
            String titulo,
            String mensaje,
            ExecutionSchedule schedule,
            ExecutionOccurrence occurrence,
            LocalDate targetDate) {
        notificationRepository.save(Notification.builder()
                .recipient(destinatario).type(tipo).title(titulo).message(mensaje)
                .schedule(schedule).occurrence(occurrence).targetDate(targetDate)
                .read(false).createdAt(LocalDateTime.now(businessClock)).build());
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationView> listMine(String username, boolean unreadOnly) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));
        List<Notification> notificaciones = unreadOnly
                ? notificationRepository.findByRecipientAndReadFalseOrderByCreatedAtDesc(user)
                : notificationRepository.findByRecipientOrderByCreatedAtDesc(user);
        return notificaciones.stream().map(this::toView).toList();
    }

    @Override
    public void markRead(Long id, String username) {
        Notification n = notificationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notificación no encontrada"));
        if (!n.getRecipient().getUsername().equals(username)) {
            throw new ResourceNotFoundException("Notificación no encontrada");
        }
        n.setRead(true);
        notificationRepository.save(n);
    }

    @Override
    public void markAllRead(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));
        List<Notification> pendientes = notificationRepository.findByRecipientAndReadFalseOrderByCreatedAtDesc(user);
        pendientes.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(pendientes);
    }

    private NotificationView toView(Notification n) {
        return NotificationView.builder()
                .id(n.getId()).type(n.getType()).title(n.getTitle()).message(n.getMessage())
                .scheduleId(n.getSchedule() != null ? n.getSchedule().getId() : null)
                .occurrenceId(n.getOccurrence() != null ? n.getOccurrence().getId() : null)
                .targetDate(n.getTargetDate())
                .dueDate(n.getOccurrence() != null ? n.getOccurrence().getDueDate() : null)
                .read(n.isRead()).createdAt(n.getCreatedAt())
                .build();
    }
}
