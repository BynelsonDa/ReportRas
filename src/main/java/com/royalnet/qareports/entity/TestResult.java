package com.royalnet.qareports.entity;

import jakarta.persistence.*;
import lombok.*;

/** Resultado de una prueba dentro de una corrida. */
@Entity
@Table(name = "test_results")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class TestResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id", nullable = false)
    private TestRun run;

    /** Null = el spec está en la raíz: grabación sin refinar, sin módulo. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_id")
    private QaModule module;

    @Column(name = "test_id", nullable = false, length = 500)
    private String testId;

    @Column(name = "spec_file", length = 400)
    private String specFile;

    @Column(length = 500)
    private String name;

    @Column(length = 20)
    private String status;

    private Long durationMs;

    @Column(columnDefinition = "text")
    private String error;

    @Column(nullable = false)
    @Builder.Default
    private boolean flaky = false;
}
