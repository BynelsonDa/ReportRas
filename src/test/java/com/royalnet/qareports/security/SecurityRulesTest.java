package com.royalnet.qareports.security;

import com.royalnet.qareports.TestSupport;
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
class SecurityRulesTest {

    @Autowired private MockMvc mvc;

    private static final String NUEVO_USUARIO = """
        {"username":"nuevo","email":"n@royalnet.com","password":"Password1!","fullName":"Nuevo QA"}
        """;

    // Anónimo: sin authenticationEntryPoint explícito en SecurityConfig, Spring puede
    // responder 401 o 403. Lo que se verifica es que quede rechazado, no el código exacto.
    @Test
    void elRegistroAnonimoQuedaRechazado() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().is4xxClientError());
    }

    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST"})
    void unAnalistaNoPuedeRegistrarUsuarios() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD"})
    void elLeadSiPuedeRegistrarUsuarios() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().isOk());
    }

    @Test
    void laIngestaAnonimaQuedaRechazada() throws Exception {
        mvc.perform(post("/api/runs").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/sync/modules").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().is4xxClientError());
    }

    @Test
    void elLoginSigueSiendoPublico() throws Exception {
        // Credenciales incorrectas: 401 del handler, no 403 de autorización.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"noexiste\",\"password\":\"loquesea\"}"))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void elEndpointDeSaludEsPublico() throws Exception {
        mvc.perform(get("/api/health"))
           .andExpect(status().isOk());
    }
}
