package com.royalnet.qareports.ingest;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.RunRequest;
import com.royalnet.qareports.dto.Dtos.RunTestDto;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.QaModuleRepository;
import com.royalnet.qareports.service.IngestService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
class CoverageTest {

    @Autowired private IngestService ingest;
    @Autowired private ProjectRepository projects;
    @Autowired private QaModuleRepository modules;

    private RunTestDto t(String id, String status) {
        return RunTestDto.builder().id(id).name("t").status(status).durationMs(1L).build();
    }

    private void correr(String repoUrl, String runId, List<RunTestDto> tests) {
        ingest.ingestRun(RunRequest.builder()
                .runId(runId).repoUrl(repoUrl).projectName("ERP").mode("conjunto")
                .total(tests.size()).tests(tests).build(), "admin");
    }

    @Test
    void dosDeCuatroPasandoDaCincuenta() {
        correr("https://git/cov1.git", "c1", List.of(
                t("atenciones/a.spec.ts:1", "passed"),
                t("atenciones/b.spec.ts:1", "passed"),
                t("atenciones/c.spec.ts:1", "failed"),
                t("atenciones/d.spec.ts:1", "failed")));

        Project p = projects.findByRepoUrl("https://git/cov1.git").orElseThrow();
        assertThat(modules.findByProjectAndName(p, "atenciones").orElseThrow().getCoverage()).isEqualTo(50);
    }

    @Test
    void soloCuentaElUltimoResultadoDeCadaTest() {
        correr("https://git/cov2.git", "c2a", List.of(t("atenciones/a.spec.ts:1", "failed")));
        correr("https://git/cov2.git", "c2b", List.of(t("atenciones/a.spec.ts:1", "passed")));

        Project p = projects.findByRepoUrl("https://git/cov2.git").orElseThrow();
        assertThat(modules.findByProjectAndName(p, "atenciones").orElseThrow().getCoverage()).isEqualTo(100);
    }
}
