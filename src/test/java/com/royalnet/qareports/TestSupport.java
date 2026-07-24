package com.royalnet.qareports;

import com.google.api.services.drive.Drive;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * GoogleDriveConfig construye el bean Drive leyendo un archivo de credenciales
 * que no existe en el repositorio: sin este reemplazo el contexto no arranca.
 */
@TestConfiguration
public class TestSupport {

    @Bean
    @Primary
    public Drive googleDriveService() {
        return Mockito.mock(Drive.class);
    }
}
