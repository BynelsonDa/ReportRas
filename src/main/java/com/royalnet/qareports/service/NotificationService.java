package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.entity.ExecutionOccurrence;

import java.util.List;

public interface NotificationService {
    void notifyDueToday(ExecutionOccurrence occurrence);
    void notifyOverdue(ExecutionOccurrence occurrence);
    List<NotificationView> listMine(String username, boolean unreadOnly);
    void markRead(Long id, String username);
    void markAllRead(String username);
}
