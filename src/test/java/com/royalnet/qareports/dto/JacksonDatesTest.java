package com.royalnet.qareports.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.royalnet.qareports.TestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El panel del líder parsea las fechas que devuelve la API. Este test fija el
 * formato: si algún día se agrega configuración de Jackson que lo cambie, falla
 * acá y no en el navegador.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
class JacksonDatesTest {

    @Autowired private ObjectMapper mapper;

    @Test
    void localDateTimeViajaComoTextoIso8601() throws Exception {
        LocalDateTime momento = LocalDateTime.of(2026, 7, 28, 10, 15, 2, 120_000_000);

        String json = mapper.writeValueAsString(Map.of("recibida", momento));

        assertThat(json).isEqualTo("{\"recibida\":\"2026-07-28T10:15:02.12\"}");
    }
}
