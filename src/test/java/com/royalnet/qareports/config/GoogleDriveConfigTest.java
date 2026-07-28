package com.royalnet.qareports.config;

import com.google.api.services.drive.Drive;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El bean Drive tiene que existir aunque no haya credenciales: sin él, la cadena
 * GoogleDriveService -> QaModuleServiceImpl -> ModuleController deja de inyectarse
 * y la aplicación no arranca en ningún entorno que no sea el perfil de test.
 */
class GoogleDriveConfigTest {

    @Test
    void sinArchivoDeCredencialesDevuelveUnDriveEnVezDeLanzar() throws Exception {
        GoogleDriveConfig config = new GoogleDriveConfig();
        ReflectionTestUtils.setField(config, "credentialsResource",
                new ClassPathResource("no-existe-google-credentials.json"));

        Drive drive = config.googleDriveService();

        assertThat(drive).isNotNull();
    }
}
