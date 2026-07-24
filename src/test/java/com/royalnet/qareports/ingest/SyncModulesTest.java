package com.royalnet.qareports.ingest;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.dto.Dtos.SyncModulesRequest;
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
class SyncModulesTest {

    @Autowired private IngestService ingest;
    @Autowired private ProjectRepository projects;
    @Autowired private QaModuleRepository modules;

    private SyncModulesRequest req(String repoUrl, List<String> mods) {
        return SyncModulesRequest.builder().repoUrl(repoUrl).projectName("ERP").modules(mods).build();
    }

    @Test
    void creaElProyectoYSusModulosLaPrimeraVez() {
        ingest.syncModules(req("https://git/sync1.git", List.of("atenciones", "facturacion")));

        Project p = projects.findByRepoUrl("https://git/sync1.git").orElseThrow();
        assertThat(modules.findByProjectAndName(p, "atenciones")).isPresent();
        assertThat(modules.findByProjectAndName(p, "facturacion")).isPresent();
    }

    @Test
    void sincronizarDosVecesNoDuplica() {
        ingest.syncModules(req("https://git/sync2.git", List.of("atenciones")));
        ingest.syncModules(req("https://git/sync2.git", List.of("atenciones")));

        Project p = projects.findByRepoUrl("https://git/sync2.git").orElseThrow();
        assertThat(modules.findAll().stream()
                .filter(m -> m.getProject() != null && m.getProject().getId().equals(p.getId()))
                .toList()).hasSize(1);
    }

    @Test
    void noBorraLosModulosQueDejanDeAparecer() {
        ingest.syncModules(req("https://git/sync3.git", List.of("atenciones", "facturacion")));
        ingest.syncModules(req("https://git/sync3.git", List.of("atenciones")));

        Project p = projects.findByRepoUrl("https://git/sync3.git").orElseThrow();
        assertThat(modules.findByProjectAndName(p, "facturacion")).isPresent();
    }

    @Test
    void elProyectoSeReusaSiLaRepoUrlYaExiste() {
        ingest.syncModules(req("https://git/sync4.git", List.of("a")));
        ingest.syncModules(req("https://git/sync4.git", List.of("b")));
        assertThat(projects.findAll().stream().filter(x -> x.getRepoUrl().equals("https://git/sync4.git")).toList()).hasSize(1);
    }
}
