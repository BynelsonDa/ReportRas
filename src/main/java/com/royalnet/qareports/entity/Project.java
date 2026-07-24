package com.royalnet.qareports.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Un repositorio de pruebas ("vista" en RunQA). Se correlaciona entre escritorios
 * por repoUrl: el id local de RunQA es un slug del nombre que escribió el QA y no
 * sirve como clave global.
 */
@Entity
@Table(name = "projects")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "repo_url", nullable = false, unique = true, length = 500)
    private String repoUrl;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @CreationTimestamp
    private LocalDateTime createdAt;
}
