package com.royalnet.qareports.controller;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.TestResultRepository;
import com.royalnet.qareports.repository.TestRunRepository;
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
class RunStatsControllerTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private TestRunRepository runRepository;
    @Autowired private TestResultRepository resultRepository;

    @BeforeEach
    void sembrar() {
        resultRepository.deleteAll();
        runRepository.deleteAll();

        Project erp = projectRepository.save(Project.builder()
                .name("ERP").repoUrl("https://git/erp-" + System.nanoTime() + ".git").active(true).build());

        runRepository.save(TestRun.builder().project(erp).runId("ok-" + System.nanoTime())
                .total(10).passed(9).failed(1).skipped(0).durationMs(2000L)
                .startedAt(LocalDateTime.now().minusDays(1)).build());

        runRepository.save(TestRun.builder().project(erp).runId("descartada-" + System.nanoTime())
                .total(10).passed(0).failed(10).skipped(0).durationMs(2000L)
                .startedAt(LocalDateTime.now().minusDays(1)).discardedByQa(true).build());
    }

    @Test
    @WithMockUser(roles = "QA_LEAD")
    void devuelveLosCuatroBloquesSinContarLasDescartadas() throws Exception {
        mvc.perform(get("/api/runs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.general.totalRuns").value(1))
                .andExpect(jsonPath("$.data.general.passRate").value(0.9))
                .andExpect(jsonPath("$.data.byProject[0].name").value("ERP"))
                .andExpect(jsonPath("$.data.trend.length()").value(12));
    }

    @Test
    @WithMockUser(roles = "QA_ANALYST")
    void unAnalistaNoPuedeVerLasMetricas() throws Exception {
        mvc.perform(get("/api/runs/stats")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "QA_LEAD")
    void sinCorridasDevuelve200ConLaMismaEstructura() throws Exception {
        runRepository.deleteAll();

        mvc.perform(get("/api/runs/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.general.totalRuns").value(0))
                .andExpect(jsonPath("$.data.general.passRate").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.byUser.length()").value(0))
                .andExpect(jsonPath("$.data.trend.length()").value(12));
    }

    // 401 y no 403: al anónimo lo resuelve el authenticationEntryPoint de
    // SecurityConfig. Ahí está la diferencia con unAnalistaNoPuedeVerLasMetricas,
    // que sí está autenticado y por eso cae en el 403 del AccessDeniedHandler.
    @Test
    void sinSesionNoSeAccede() throws Exception {
        mvc.perform(get("/api/runs/stats")).andExpect(status().isUnauthorized());
    }
}
