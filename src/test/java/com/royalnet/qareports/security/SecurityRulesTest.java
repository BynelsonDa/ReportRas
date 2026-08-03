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

    // Anónimo: 401, no 403. Lo fija el authenticationEntryPoint de SecurityConfig,
    // y el código exacto es parte del contrato con el panel, que solo vuelve al
    // login cuando ve un 401.
    @Test
    void elAltaAnonimaDeUsuariosQuedaRechazada() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().isUnauthorized());
    }

    // Autenticado pero sin permisos: 403, no 401. Ese camino pasa por el
    // AccessDeniedHandler y no por el entry point, así que agregar el entry point
    // no lo cambió. La distinción es la que le permite al panel separar "volvé a
    // entrar" de "no tenés permiso".
    @Test
    @WithMockUser(username = "ana", roles = {"QA_ANALYST", "VIEWER"})
    void unAnalistaNoPuedeGestionarUsuarios() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isForbidden());
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().isForbidden());
    }

    // Cambio deliberado de permisos: el QA_LEAD podía crear usuarios vía
    // /api/auth/register y ahora no. La gestión de usuarios es solo de INFRA.
    @Test
    @WithMockUser(username = "lead", roles = {"QA_LEAD", "QA_ANALYST", "VIEWER"})
    void elLeadYaNoPuedeGestionarUsuarios() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isForbidden());
    }

    // @WithMockUser no pasa por QaUserDetailsService, así que no expande la
    // jerarquía: hay que listar los cuatro roles a mano. Un JWT real sí la expande
    // (lo cubre QaUserDetailsServiceTest).
    @Test
    @WithMockUser(username = "infra", roles = {"INFRA", "QA_LEAD", "QA_ANALYST", "VIEWER"})
    void infraGestionaUsuariosYTambienIngiereCorridasDeRunQa() throws Exception {
        mvc.perform(get("/api/users")).andExpect(status().isOk());
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().isOk());
        // La ingesta de RunQA, que es el motivo de todo esto: con "{}" el cuerpo
        // es inválido, pero lo que se verifica es que INFRA atraviesa la
        // autorización y no rebota con 403.
        mvc.perform(post("/api/runs").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
        mvc.perform(post("/api/sync/modules").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest());
    }

    @Test
    void laIngestaAnonimaQuedaRechazada() throws Exception {
        mvc.perform(post("/api/runs").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/sync/modules").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isUnauthorized());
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
