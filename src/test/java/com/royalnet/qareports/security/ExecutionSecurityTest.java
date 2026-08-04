package com.royalnet.qareports.security;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class ExecutionSecurityTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository userRepository;

    private Long anaFixtureId;

    @BeforeEach
    void crearAnalistaParaNotificaciones() {
        if (userRepository.findByUsername("ana").isEmpty()) {
            anaFixtureId = userRepository.save(User.builder()
                    .username("ana")
                    .email("ana.task12@royalnet.test")
                    .password("irrelevant-for-mock-user")
                    .fullName("Ana Analista")
                    .role(UserRole.QA_ANALYST)
                    .active(true)
                    .build()).getId();
        }
    }

    @AfterEach
    void eliminarAnalistaDePrueba() {
        if (anaFixtureId != null) {
            userRepository.deleteById(anaFixtureId);
        }
    }

    @Test
    void verElCalendarioAnonimoQuedaRechazado() throws Exception {
        mvc.perform(get("/api/executions/occurrences?from=2026-08-01&to=2026-08-31"))
           .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST", "VIEWER"})
    void unAnalistaPuedeVerPeroNoProgramar() throws Exception {
        mvc.perform(get("/api/executions/occurrences?from=2026-08-01&to=2026-08-31"))
           .andExpect(status().isOk());
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD", "QA_ANALYST", "VIEWER"})
    void unLiderPuedeProgramar() throws Exception {
        // Cuerpo inválido a propósito: lo que se verifica es que atraviesa la
        // autorización (400 de validación, no 403).
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "infra", roles = {"INFRA", "QA_LEAD", "QA_ANALYST", "VIEWER"})
    void infraTambienPuedeProgramar() throws Exception {
        mvc.perform(post("/api/executions").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST", "VIEWER"})
    void cadaQuienAdministraSusPropiasNotificaciones() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isOk());
    }

    @Test
    void lasNotificacionesAnonimasQuedanRechazadas() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
    }
}
