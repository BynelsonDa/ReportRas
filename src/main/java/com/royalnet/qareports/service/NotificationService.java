package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.ExecutionOccurrence;
import com.royalnet.qareports.entity.ExecutionSchedule;
import com.royalnet.qareports.entity.User;

import java.time.LocalDate;
import java.util.List;

public interface NotificationService {
    void notifyAssigned(ExecutionSchedule schedule, LocalDate targetDate);
    void notifyUpdated(ExecutionSchedule schedule, LocalDate targetDate);
    void notifyRemoved(ExecutionSchedule schedule, User previousAssignee, LocalDate targetDate);
    void notifyCancelled(ExecutionSchedule schedule, LocalDate targetDate);
    void notifyReactivated(ExecutionSchedule schedule, LocalDate targetDate);
    void notifyDueToday(ExecutionOccurrence occurrence);
    void notifyOverdue(ExecutionOccurrence occurrence);
    List<NotificationView> listMine(String username, boolean unreadOnly);
    void markRead(Long id, String username);
    void markAllRead(String username);
}
