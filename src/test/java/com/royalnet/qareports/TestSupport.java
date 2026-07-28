package com.royalnet.qareports;

import com.google.api.services.drive.Drive;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Proporciona un mock del servicio Google Drive para el perfil "test",
 * manteniendo las pruebas aisladas del cliente real de Google Drive.
 */
@TestConfiguration
public class TestSupport {

    @Bean
    @Primary
    public Drive googleDriveService() {
        return Mockito.mock(Drive.class);
    }
}
