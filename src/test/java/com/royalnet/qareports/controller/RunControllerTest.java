package com.royalnet.qareports.controller;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.*;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class RunControllerTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private TestRunRepository runRepository;
    @Autowired private TestResultRepository resultRepository;
    @Autowired private QaModuleRepository moduleRepository;

    private Long idCorridaConResultados;

    @BeforeEach
    void sembrar() {
        resultRepository.deleteAll();
        runRepository.deleteAll();

        Project erp = projectRepository.save(Project.builder()
                .name("ERP").repoUrl("https://git/erp-" + System.nanoTime() + ".git").active(true).build());

        guardar(erp, "run-vieja", LocalDateTime.of(2026, 7, 20, 8, 0));
        TestRun nueva = guardar(erp, "run-nueva", LocalDateTime.of(2026, 7, 28, 8, 0));

        QaModule modulo = moduleRepository.save(QaModule.builder()
                .project(erp).name("atenciones").status(ModuleStatus.IN_PROGRESS).coverage(0).build());

        resultRepository.save(TestResult.builder()
                .run(nueva).module(modulo)
                .testId("test/atenciones/login.spec.ts:12").name("ingresa bien")
                .specFile("test/atenciones/login.spec.ts").status("passed").durationMs(2100L)
                .build());
        // Sin módulo: spec en la raíz del repo.
        resultRepository.save(TestResult.builder()
                .run(nueva).module(null)
                .testId("suelto.spec.ts:3").name("prueba suelta")
                .specFile("suelto.spec.ts").status("failed").durationMs(900L)
                .error("TimeoutError: locator.click")
                .build());

        idCorridaConResultados = nueva.getId();
    }

    private TestRun guardar(Project project, String runId, LocalDateTime recibida) {
        TestRun run = runRepository.save(TestRun.builder()
                .project(project).runId(runId).mode("conjunto")
                .total(2).passed(1).failed(1).skipped(0).durationMs(3000L)
                .build());
        run.setReceivedAt(recibida);
        return runRepository.saveAndFlush(run);
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD"})
    void elListadoDevuelveLasMasRecientesPrimeroYRespetaElContrato() throws Exception {
        mvc.perform(get("/api/runs"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.success").value(true))
           .andExpect(jsonPath("$.data.content[0].runId").value("run-nueva"))
           .andExpect(jsonPath("$.data.content[1].runId").value("run-vieja"))
           .andExpect(jsonPath("$.data.content[0].project.name").value("ERP"))
           .andExpect(jsonPath("$.data.content[0].total").value(2))
           .andExpect(jsonPath("$.data.page").value(0))
           .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD"})
    void elListadoNoTraeLosResultadosIndividuales() throws Exception {
        mvc.perform(get("/api/runs"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.content[0].results").doesNotExist());
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD"})
    void elSizeSeRecortaAlTope() throws Exception {
        mvc.perform(get("/api/runs").param("size", "5000"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.size").value(100));
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD"})
    void elDetalleTraeLosResultadosYAceptaModuloNulo() throws Exception {
        mvc.perform(get("/api/runs/" + idCorridaConResultados))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.runId").value("run-nueva"))
           .andExpect(jsonPath("$.data.results.length()").value(2))
           .andExpect(jsonPath("$.data.results[0].module.name").value("atenciones"))
           .andExpect(jsonPath("$.data.results[1].module").doesNotExist())
           .andExpect(jsonPath("$.data.results[1].error").value("TimeoutError: locator.click"));
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD"})
    void unaCorridaInexistenteDevuelve404() throws Exception {
        mvc.perform(get("/api/runs/999999"))
           .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST"})
    void unAnalistaNoPuedeLeerLasCorridas() throws Exception {
        mvc.perform(get("/api/runs")).andExpect(status().isForbidden());
        mvc.perform(get("/api/runs/1")).andExpect(status().isForbidden());
    }

    // 401, no un 4xx cualquiera: lo fija el authenticationEntryPoint de
    // SecurityConfig y el panel depende del código exacto para volver al login.
    @Test
    void anonimoQuedaRechazado() throws Exception {
        mvc.perform(get("/api/runs")).andExpect(status().isUnauthorized());
    }
}
