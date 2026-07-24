package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.service.IngestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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
}
