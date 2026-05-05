package com.royalnet.qareports.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "module_files")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ModuleFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String originalName;

    @Column(nullable = false, length = 100)
    private String mimeType;

    // Tamaño en bytes
    private Long sizeBytes;

    // ID del archivo en Google Drive
    @Column(nullable = false, length = 200)
    private String driveFileId;

    // URL directa de visualización/descarga desde Drive
    @Column(length = 500)
    private String driveViewUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_id", nullable = false)
    private QaModule module;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by")
    private User uploadedBy;

    @CreationTimestamp
    private LocalDateTime uploadedAt;
}
