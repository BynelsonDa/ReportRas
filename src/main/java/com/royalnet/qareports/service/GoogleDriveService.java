package com.royalnet.qareports.service;

import com.google.api.client.http.InputStreamContent;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@Service("googleDriveFileService")
@RequiredArgsConstructor
@Slf4j
public class GoogleDriveService {

    private final Drive drive;

    @Value("${google.drive.root-folder-id}")
    private String rootFolderId;

    /**
     * Crea una carpeta en Drive dentro de la carpeta raíz QA.
     * Se usa para crear la carpeta de cada módulo.
     */
    public String createFolder(String folderName, String parentFolderId) throws IOException {
        File folderMetadata = new File();
        folderMetadata.setName(folderName);
        folderMetadata.setMimeType("application/vnd.google-apps.folder");
        folderMetadata.setParents(List.of(parentFolderId != null ? parentFolderId : rootFolderId));

        File folder = drive.files().create(folderMetadata)
                .setFields("id, name")
                .execute();

        log.info("Carpeta creada en Drive: {} ({})", folderName, folder.getId());
        return folder.getId();
    }

    /**
     * Sube un archivo a la carpeta Drive del módulo.
     */
    public DriveFileResult uploadFile(MultipartFile file, String parentFolderId) throws IOException {
        File fileMetadata = new File();
        fileMetadata.setName(file.getOriginalFilename());
        fileMetadata.setParents(List.of(parentFolderId != null ? parentFolderId : rootFolderId));

        InputStreamContent mediaContent = new InputStreamContent(
                file.getContentType(),
                file.getInputStream()
        );

        File uploadedFile = drive.files().create(fileMetadata, mediaContent)
                .setFields("id, name, webViewLink, size")
                .execute();

        // Dar permiso de lectura a cualquiera con el enlace
        Permission permission = new Permission();
        permission.setType("anyone");
        permission.setRole("reader");
        drive.permissions().create(uploadedFile.getId(), permission).execute();

        log.info("Archivo subido a Drive: {} ({})", uploadedFile.getName(), uploadedFile.getId());

        return new DriveFileResult(
                uploadedFile.getId(),
                uploadedFile.getWebViewLink(),
                uploadedFile.getSize()
        );
    }

    /**
     * Elimina un archivo de Drive.
     */
    public void deleteFile(String driveFileId) throws IOException {
        drive.files().delete(driveFileId).execute();
        log.info("Archivo eliminado de Drive: {}", driveFileId);
    }

    public record DriveFileResult(String fileId, String viewUrl, Long sizeBytes) {}
}
