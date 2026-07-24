package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestRun;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class TestRunRepositoryTest {

    @Autowired private ProjectRepository projects;
    @Autowired private TestRunRepository runs;

    private Project unProyecto() {
        return projects.save(Project.builder().name("ERP").repoUrl("https://git/erp.git").build());
    }

    @Test
    void encuentraLaCorridaPorProyectoYRunId() {
        Project p = unProyecto();
        runs.save(TestRun.builder().project(p).runId("run-1").build());
        assertThat(runs.findByProjectAndRunId(p, "run-1")).isPresent();
        assertThat(runs.findByProjectAndRunId(p, "run-9")).isEmpty();
    }

    @Test
    void elMismoRunIdNoSePuedeRepetirEnElMismoProyecto() {
        Project p = unProyecto();
        runs.save(TestRun.builder().project(p).runId("run-1").build());
        assertThatThrownBy(() -> runs.saveAndFlush(TestRun.builder().project(p).runId("run-1").build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void elMismoRunIdSiPuedeExistirEnProyectosDistintos() {
        Project a = unProyecto();
        Project b = projects.save(Project.builder().name("Medical").repoUrl("https://git/med.git").build());
        runs.save(TestRun.builder().project(a).runId("run-1").build());
        runs.saveAndFlush(TestRun.builder().project(b).runId("run-1").build());
        assertThat(runs.findAll()).hasSize(2);
    }
}
