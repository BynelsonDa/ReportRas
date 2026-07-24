package com.royalnet.qareports.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** Una ejecución de pruebas reportada por un escritorio RunQA. */
@Entity
@Table(name = "test_runs",
       uniqueConstraints = @UniqueConstraint(name = "uk_run_project_runid", columnNames = {"project_id", "run_id"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TestRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Id que genera RunQA. Único por proyecto: da idempotencia ante reenvíos. */
    @Column(name = "run_id", nullable = false, length = 100)
    private String runId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;

    /** Reloj del servidor: los escritorios pueden ir desfasados. */
    @CreationTimestamp
    private LocalDateTime receivedAt;

    @Column(length = 20)
    private String mode;

    private Integer total;
    private Integer passed;
    private Integer failed;
    private Integer skipped;
    private Long durationMs;

    /** El QA eligió "Descartar" en su equipo; la corrida se guarda igual. */
    @Column(name = "discarded_by_qa", nullable = false)
    @Builder.Default
    private boolean discardedByQa = false;
}
