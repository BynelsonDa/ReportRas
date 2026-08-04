package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestRun;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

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

    // --- Consultas paginadas (Task 3) ---
    // Nota: la siembra NO usa @BeforeEach porque esta clase reutiliza el mismo
    // contexto @DataJpaTest que los tres tests de arriba; con @BeforeEach las
    // filas de estos tests contaminarían el conteo de "findAll" de aquellos.
    // Por eso cada test nuevo llama a sembrarDosProyectosConCorridas() a mano.

    private Project erp;
    private Project medical;

    private void sembrarDosProyectosConCorridas() {
        erp = projects.save(Project.builder()
                .name("ERP-paginado").repoUrl("https://git/erp-paginado.git").active(true).build());
        medical = projects.save(Project.builder()
                .name("Medical-paginado").repoUrl("https://git/medical-paginado.git").active(true).build());

        // receivedAt lo pone @CreationTimestamp, así que se fija a mano para poder
        // afirmar el orden: sin esto las tres filas comparten el mismo instante.
        guardar(erp, "run-vieja", LocalDateTime.of(2026, 7, 20, 8, 0));
        guardar(erp, "run-nueva", LocalDateTime.of(2026, 7, 28, 8, 0));
        guardar(medical, "run-medical", LocalDateTime.of(2026, 7, 24, 8, 0));
    }

    private void guardar(Project project, String runId, LocalDateTime recibida) {
        TestRun run = runs.save(TestRun.builder()
                .project(project).runId(runId).total(1).passed(1).failed(0).skipped(0)
                .build());
        run.setReceivedAt(recibida);
        runs.saveAndFlush(run);
    }

    @Test
    void devuelveLasCorridasMasRecientesPrimero() {
        sembrarDosProyectosConCorridas();
        Page<TestRun> page = runs.findAllBy(
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "receivedAt")));

        assertThat(page.getContent()).extracting(TestRun::getRunId)
                .containsExactly("run-nueva", "run-medical", "run-vieja");
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @Test
    void elFiltroPorProyectoExcluyeLasCorridasDeOtros() {
        sembrarDosProyectosConCorridas();
        Page<TestRun> page = runs.findByProjectId(medical.getId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "receivedAt")));

        assertThat(page.getContent()).extracting(TestRun::getRunId)
                .containsExactly("run-medical");
    }

    @Test
    void laPaginacionRecortaYReportaElTotalCompleto() {
        sembrarDosProyectosConCorridas();
        Page<TestRun> page = runs.findAllBy(
                PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "receivedAt")));

        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    @Test
    void findAllWithProjectAndUser_traeTodasLasCorridasIncluidasLasDescartadas() {
        Project proyecto = projects.save(Project.builder()
                .name("ERP").repoUrl("https://git/erp-" + System.nanoTime() + ".git").active(true).build());

        runs.save(TestRun.builder().project(proyecto).runId("normal-" + System.nanoTime())
                .total(2).passed(2).failed(0).skipped(0).durationMs(1000L).build());
        runs.save(TestRun.builder().project(proyecto).runId("descartada-" + System.nanoTime())
                .total(2).passed(0).failed(2).skipped(0).durationMs(1000L).discardedByQa(true).build());

        List<TestRun> todas = runs.findAllWithProjectAndUser();

        assertThat(todas).hasSizeGreaterThanOrEqualTo(2);
        assertThat(todas).anyMatch(TestRun::isDiscardedByQa);
        // Nota: el @EntityGraph de findAllWithProjectAndUser() no queda cubierto por este test.
        // En una transacción de test, la asociación Project viene inicializada desde la caché de
        // primer nivel de la persistence context, incluso sin @EntityGraph. Verificar el efecto
        // real de la anotación exigiría contar consultas con generate_statistics activado.
    }
}
