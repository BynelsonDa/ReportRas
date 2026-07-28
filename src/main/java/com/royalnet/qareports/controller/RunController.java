package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.ApiResponse;
import com.royalnet.qareports.dto.Dtos.RunDetail;
import com.royalnet.qareports.dto.Dtos.RunPage;
import com.royalnet.qareports.service.RunQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Lectura de corridas para el panel del líder. Solo QA_LEAD: los analistas
 * conservan permiso únicamente de ingesta.
 */
@RestController
@RequestMapping("/api/runs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('QA_LEAD')")
public class RunController {

    private final RunQueryService runQueryService;

    // GET /api/runs?projectId=1&page=0&size=20
    @GetMapping
    public ResponseEntity<ApiResponse<RunPage>> listRuns(
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        return ResponseEntity.ok(ApiResponse.ok(runQueryService.listRuns(projectId, page, size)));
    }

    // GET /api/runs/{id}
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RunDetail>> getRun(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(runQueryService.getRun(id)));
    }
}
