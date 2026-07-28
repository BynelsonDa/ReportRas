package com.royalnet.qareports.config;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.DriveScopes;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.GoogleCredentials;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

/**
 * Excluida del perfil "test": el bean Drive real intentaría leer credenciales
 * de Google que no existen en el entorno de test (ver TestSupport, que provee
 * un mock @Primary bajo el mismo nombre de bean para ese perfil).
 */
@Slf4j
@Configuration
@Profile("!test")
public class GoogleDriveConfig {

    @Value("${google.drive.credentials-path}")
    private Resource credentialsResource;

    @Bean
    public Drive googleDriveService() throws GeneralSecurityException, IOException {
        HttpRequestInitializer initializer = null;

        if (credentialsResource != null && credentialsResource.exists()) {
            GoogleCredentials credentials = GoogleCredentials
                    .fromStream(credentialsResource.getInputStream())
                    .createScoped(List.of(DriveScopes.DRIVE));
            initializer = new HttpCredentialsAdapter(credentials);
        } else {
            log.warn("Sin credenciales de Google Drive: el cliente queda sin autenticar y "
                    + "cualquier operación contra Drive fallará. La ingesta de corridas no lo usa.");
        }

        return new Drive.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                GsonFactory.getDefaultInstance(),
                initializer)
                .setApplicationName("QA Reports - ROYALNET")
                .build();
    }
}
