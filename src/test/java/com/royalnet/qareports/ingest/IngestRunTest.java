package com.royalnet.qareports.ingest;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.RunRequest;
import com.royalnet.qareports.dto.Dtos.RunTestDto;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestResult;
import com.royalnet.qareports.repository.*;
import com.royalnet.qareports.service.IngestService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
@Transactional
class IngestRunTest {

    @Autowired private IngestService ingest;
    @Autowired private ProjectRepository projects;
    @Autowired private QaModuleRepository modules;
    @Autowired private TestRunRepository runs;
    @Autowired private TestResultRepository results;

    private RunRequest run(String repoUrl, String runId, List<RunTestDto> tests) {
        return RunRequest.builder()
                .runId(runId).repoUrl(repoUrl).projectName("ERP")
                .mode("conjunto").total(tests.size()).passed(tests.size())
                .failed(0).skipped(0).durationMs(1000L).discardedByQa(false)
                .tests(tests).build();
    }

    private RunTestDto test(String id, String status, Integer retry) {
        return RunTestDto.builder().id(id).name("un test").status(status)
                .durationMs(10L).error(null).retry(retry).build();
    }

    @Test
    void guardaLaCorridaYAtribuyeCadaTestASuModulo() {
        ingest.ingestRun(run("https://git/r1.git", "run-1",
                List.of(test("atenciones/cobros.spec.ts:12", "passed", null))), "admin");

        Project p = projects.findByRepoUrl("https://git/r1.git").orElseThrow();
        assertThat(runs.findByProjectAndRunId(p, "run-1")).isPresent();

        var modulo = modules.findByProjectAndName(p, "atenciones").orElseThrow();
        List<TestResult> deEseModulo = results.findByModule(modulo);
        assertThat(deEseModulo).hasSize(1);
        assertThat(deEseModulo.get(0).getSpecFile()).isEqualTo("atenciones/cobros.spec.ts");
    }

    @Test
    void unSpecEnLaRaizQuedaSinModulo() {
        ingest.ingestRun(run("https://git/r2.git", "run-2",
                List.of(test("sin-refinar.spec.ts:3", "passed", null))), "admin");

        var todos = results.findAll().stream()
                .filter(r -> "sin-refinar.spec.ts:3".equals(r.getTestId())).toList();
        assertThat(todos).hasSize(1);
        assertThat(todos.get(0).getModule()).isNull();
    }

    @Test
    void elReenvioDelMismoRunIdNoDuplica() {
        var tests = List.of(test("atenciones/x.spec.ts:1", "passed", null));
        assertThat(ingest.ingestRun(run("https://git/r3.git", "run-3", tests), "admin")).isTrue();
        assertThat(ingest.ingestRun(run("https://git/r3.git", "run-3", tests), "admin")).isFalse();

        Project p = projects.findByRepoUrl("https://git/r3.git").orElseThrow();
        assertThat(runs.findAll().stream().filter(r -> r.getProject().getId().equals(p.getId())).toList()).hasSize(1);
    }

    @Test
    void unRetryMayorQueCeroMarcaElTestComoFlaky() {
        ingest.ingestRun(run("https://git/r4.git", "run-4",
                List.of(test("atenciones/flaky.spec.ts:5", "passed", 2))), "admin");

        var r = results.findAll().stream()
                .filter(x -> "atenciones/flaky.spec.ts:5".equals(x.getTestId())).findFirst().orElseThrow();
        assertThat(r.isFlaky()).isTrue();
    }

    @Test
    void elUsuarioSaleDelNombreRecibidoYNoDelCuerpo() {
        ingest.ingestRun(run("https://git/r5.git", "run-5",
                List.of(test("atenciones/x.spec.ts:1", "passed", null))), "admin");

        Project p = projects.findByRepoUrl("https://git/r5.git").orElseThrow();
        var corrida = runs.findByProjectAndRunId(p, "run-5").orElseThrow();
        assertThat(corrida.getUser()).isNotNull();
        assertThat(corrida.getUser().getUsername()).isEqualTo("admin");
    }
}
