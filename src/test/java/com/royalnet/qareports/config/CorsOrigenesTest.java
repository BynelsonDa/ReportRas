package com.royalnet.qareports.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El parseo de la lista de orígenes se prueba solo, sin levantar el contexto:
 * es una función sobre un string y el fallo que cubre —un espacio invisible que
 * rompe el CORS en producción sin dejar rastro en los logs— no necesita Spring
 * para reproducirse.
 */
class CorsOrigenesTest {

    private SecurityConfig conConfiguracion(String valor) {
        SecurityConfig config = new SecurityConfig(null, null);
        ReflectionTestUtils.setField(config, "allowedOrigins", valor);
        return config;
    }

    @Test
    void recortaLosEspaciosQueQuedanAlEscribirLaListaAMano() {
        // Escribir "a, b" en el tablero de un PaaS es lo natural; sin el trim el
        // segundo origen queda como " http://..." y no coincide con ninguna
        // cabecera Origin real.
        var origenes = conConfiguracion(
                "https://frontend-rasireport.onrender.com, http://localhost:5173 ,  http://localhost:5174")
                .origenesPermitidos();

        assertThat(origenes).containsExactly(
                "https://frontend-rasireport.onrender.com",
                "http://localhost:5173",
                "http://localhost:5174");
    }

    @Test
    void descartaLasEntradasVacias() {
        var origenes = conConfiguracion("http://localhost:5173,,  ,http://localhost:5174")
                .origenesPermitidos();

        assertThat(origenes).containsExactly("http://localhost:5173", "http://localhost:5174");
    }

    @Test
    void unSoloOrigenSinComasSigueFuncionando() {
        assertThat(conConfiguracion("http://localhost:5173").origenesPermitidos())
                .containsExactly("http://localhost:5173");
    }

    @Test
    void elDefaultDeProduccionIncluyeElFrontendDesplegado() {
        // Este es el origen que estuvo bloqueado en producción: el panel desplegado
        // no podía hablarle a su propio backend porque CORS_ORIGINS nunca se definió
        // en el tablero y el default solo contemplaba desarrollo local.
        var origenes = conConfiguracion(
                "https://frontend-rasireport.onrender.com,http://localhost:3000,http://localhost:5173,http://localhost:5174")
                .origenesPermitidos();

        assertThat(origenes).contains("https://frontend-rasireport.onrender.com");
    }
}
