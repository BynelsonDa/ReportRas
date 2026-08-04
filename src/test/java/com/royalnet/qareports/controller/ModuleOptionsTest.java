package com.royalnet.qareports.controller;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.Project;
import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.enums.ModuleStatus;
import com.royalnet.qareports.repository.ProjectRepository;
import com.royalnet.qareports.repository.QaModuleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class ModuleOptionsTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private QaModuleRepository moduleRepository;

    @Test
    @WithMockUser(roles = {"VIEWER"})
    void devuelveSoloLosModulosDeEseProyecto() throws Exception {
        Project p1 = projectRepository.save(Project.builder().name("P1").repoUrl("https://git/opt1").build());
        Project p2 = projectRepository.save(Project.builder().name("P2").repoUrl("https://git/opt2").build());
        moduleRepository.save(QaModule.builder().project(p1).name("login").status(ModuleStatus.NOT_STARTED).coverage(0).build());
        moduleRepository.save(QaModule.builder().project(p2).name("cobros").status(ModuleStatus.NOT_STARTED).coverage(0).build());

        mvc.perform(get("/api/modules/by-project/" + p1.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("login"));
    }

    @Test
    @WithMockUser(roles = {"VIEWER"})
    void unProyectoInexistenteDaNotFound() throws Exception {
        mvc.perform(get("/api/modules/by-project/999999"))
                .andExpect(status().isNotFound());
    }
}
