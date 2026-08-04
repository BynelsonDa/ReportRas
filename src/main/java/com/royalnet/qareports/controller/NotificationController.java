package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.ApiResponse;
import com.royalnet.qareports.dto.Dtos.NotificationView;
import com.royalnet.qareports.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationView>>> listar(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.listMine(auth.getName(), unreadOnly)));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ApiResponse<Void>> marcarLeida(@PathVariable Long id, Authentication auth) {
        notificationService.markRead(id, auth.getName());
        return ResponseEntity.ok(ApiResponse.ok("Notificación marcada como leída", null));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> marcarTodasLeidas(Authentication auth) {
        notificationService.markAllRead(auth.getName());
        return ResponseEntity.ok(ApiResponse.ok("Notificaciones marcadas como leídas", null));
    }
}
