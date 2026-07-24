package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.service.IngestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class IngestController {

    private final IngestService ingestService;

    @PostMapping("/sync/modules")
    public ResponseEntity<ApiResponse<String>> syncModules(@Valid @RequestBody SyncModulesRequest req) {
        var project = ingestService.syncModules(req);
        return ResponseEntity.ok(ApiResponse.ok("Catálogo sincronizado", project.getName()));
    }

    @PostMapping("/runs")
    public ResponseEntity<ApiResponse<String>> ingestRun(@Valid @RequestBody RunRequest req,
                                                        Authentication auth) {
        boolean created = ingestService.ingestRun(req, auth.getName());
        if (!created) return ResponseEntity.noContent().build();
        return ResponseEntity.ok(ApiResponse.ok("Corrida registrada", req.getRunId()));
    }
}
