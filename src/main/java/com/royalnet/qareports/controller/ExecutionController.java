package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.service.ExecutionScheduleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/executions")
@RequiredArgsConstructor
public class ExecutionController {

    private final ExecutionScheduleService scheduleService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<ScheduleView>>> listar(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long assignedToId,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listSchedules(
                projectId, assignedToId, auth.getName(), canSeeAll(auth))));
    }

    @GetMapping("/occurrences")
    public ResponseEntity<ApiResponse<List<OccurrenceView>>> listarOcurrencias(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listOccurrences(
                from, to, auth.getName(), canSeeAll(auth))));
    }

    @GetMapping("/projects")
    public ResponseEntity<ApiResponse<List<RunProjectRef>>> listarProyectos() {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listProjects()));
    }

    @GetMapping("/assignable-users")
    public ResponseEntity<ApiResponse<List<AssignableUserView>>> listarAsignables() {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.listAssignableUsers()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ScheduleView>> crear(
            @Valid @RequestBody ScheduleRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Ejecución programada",
                scheduleService.createSchedule(request, userDetails.getUsername())));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ScheduleView>> actualizar(
            @PathVariable Long id, @Valid @RequestBody ScheduleRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Programación actualizada",
                scheduleService.updateSchedule(id, request)));
    }

    @PatchMapping("/{id}/active")
    public ResponseEntity<ApiResponse<ScheduleView>> cambiarActivo(
            @PathVariable Long id, @Valid @RequestBody SetActiveRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                request.getActive() ? "Programación reanudada" : "Programación pausada",
                scheduleService.setActive(id, request.getActive())));
    }

    private boolean canSeeAll(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_INFRA"));
    }
}
