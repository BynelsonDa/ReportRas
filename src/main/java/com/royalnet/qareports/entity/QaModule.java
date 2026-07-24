package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.enums.ProjectType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "qa_modules",
       uniqueConstraints = @UniqueConstraint(name = "uk_module_project_name", columnNames = {"project_id", "name"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class QaModule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 500)
    private String description;

    /** Legado: lo sustituye `project`. Queda nullable hasta que se migren los endpoints de módulos. */
    @Enumerated(EnumType.STRING)
    @Column(name = "project_type")
    private ProjectType projectType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id")
    private Project project;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ModuleStatus status;

    @Column(nullable = false)
    private Integer coverage = 0;

    @Column(length = 100)
    private String assignee;

    // ID de carpeta en Google Drive específica para este módulo
    @Column(name = "drive_folder_id", length = 200)
    private String driveFolderId;

    @OneToMany(mappedBy = "module", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ModuleFile> files = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;
}
