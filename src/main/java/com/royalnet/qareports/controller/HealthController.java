package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sonda pública: permite verificar un despliegue sin credenciales y le da al
 * cliente RunQA una llamada barata para despertar el servicio antes del login.
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping("/health")
    public ResponseEntity<ApiResponse<String>> health() {
        return ResponseEntity.ok(ApiResponse.ok("ok"));
    }
}
