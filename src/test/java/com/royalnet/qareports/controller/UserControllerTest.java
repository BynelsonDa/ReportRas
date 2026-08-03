package com.royalnet.qareports.controller;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class UserControllerTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository userRepository;

    private static final String NUEVO = """
        {"username":"carla","email":"carla@royalnet.com","password":"Password1!",
         "fullName":"Carla QA","role":"QA_ANALYST"}
        """;

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void crearUsuarioLoDevuelveSinLaContrasena() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(NUEVO))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.username").value("carla"))
           .andExpect(jsonPath("$.data.role").value("QA_ANALYST"))
           .andExpect(jsonPath("$.data.active").value(true))
           .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void elUsuarioCreadoPuedeIniciarSesion() throws Exception {
        String json = NUEVO.replace("carla", "diego");
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(json))
           .andExpect(status().isOk());

        assertThat(userRepository.findByUsername("diego").orElseThrow().isActive()).isTrue();

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"diego\",\"password\":\"Password1!\"}"))
           .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void unUsernameDuplicadoSeRechaza() throws Exception {
        String json = NUEVO.replace("carla", "repetida");
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(json))
           .andExpect(status().isOk());
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(json))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.message").value("El nombre de usuario ya existe"));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void unEmailDuplicadoSeRechaza() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content(NUEVO.replace("carla", "otra-a").replace("otra-a@", "chocado@")))
           .andExpect(status().isOk());
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content(NUEVO.replace("carla", "otra-b").replace("otra-b@", "chocado@")))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.message").value("El email ya está registrado"));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void listarUsuariosNoExponeNingunaContrasena() throws Exception {
        userRepository.save(User.builder()
                .username("listada").email("listada@royalnet.com").password("hash-secreto")
                .fullName("Usuaria Listada").role(UserRole.VIEWER).build());

        mvc.perform(get("/api/users"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data[?(@.username == 'listada')]").exists())
           .andExpect(jsonPath("$.data[*].password").doesNotExist())
           .andExpect(content().string(org.hamcrest.Matchers.not(
                   org.hamcrest.Matchers.containsString("hash-secreto"))));
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void desactivarUnUsuarioLoDejaInactivo() throws Exception {
        User objetivo = userRepository.save(User.builder()
                .username("a-dar-de-baja").email("baja@royalnet.com").password("hash")
                .fullName("A Dar De Baja").role(UserRole.QA_ANALYST).build());

        mvc.perform(patch("/api/users/" + objetivo.getId() + "/active")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.active").value(false));

        assertThat(userRepository.findById(objetivo.getId()).orElseThrow().isActive()).isFalse();
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void reactivarUnUsuarioLoVuelveAHabilitar() throws Exception {
        User objetivo = userRepository.save(User.builder()
                .username("a-reactivar").email("reactivar@royalnet.com").password("hash")
                .fullName("A Reactivar").role(UserRole.QA_ANALYST).active(false).build());

        mvc.perform(patch("/api/users/" + objetivo.getId() + "/active")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":true}"))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.data.active").value(true));
    }

    @Test
    @WithMockUser(username = "el-mismo", roles = {"INFRA"})
    void nadieSePuedeDesactivarASiMismo() throws Exception {
        User yo = userRepository.save(User.builder()
                .username("el-mismo").email("elmismo@royalnet.com").password("hash")
                .fullName("El Mismo").role(UserRole.INFRA).build());

        mvc.perform(patch("/api/users/" + yo.getId() + "/active")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.message").value("No podés desactivar tu propio usuario"));

        assertThat(userRepository.findById(yo.getId()).orElseThrow().isActive()).isTrue();
    }

    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void desactivarUnUsuarioInexistenteDaNotFound() throws Exception {
        mvc.perform(patch("/api/users/999999/active")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
           .andExpect(status().isNotFound());
    }

    // El DaoAuthenticationProvider lanza LockedException por el accountLocked de
    // QaUserDetailsService. Antes escapaba hasta el handler general y volvía como
    // 500 "Error interno: User account is locked", que el panel mostraba tal cual
    // al usuario en la pantalla de login.
    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void alUsuarioDesactivadoElLoginLeExplicaPorQueEnCastellano() throws Exception {
        String json = NUEVO.replace("carla", "dada-de-baja");
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(json))
           .andExpect(status().isOk());

        Long id = userRepository.findByUsername("dada-de-baja").orElseThrow().getId();
        mvc.perform(patch("/api/users/" + id + "/active")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
           .andExpect(status().isOk());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"dada-de-baja\",\"password\":\"Password1!\"}"))
           .andExpect(status().isForbidden())
           .andExpect(jsonPath("$.message")
                   .value("Tu usuario está desactivado. Contactá a infraestructura."));
    }

    // Un cuerpo que Jackson no puede leer es culpa de quien llama: antes de tener
    // handler propio caía en el general y volvía como 500 con el detalle del parser.
    @Test
    @WithMockUser(username = "admin", roles = {"INFRA"})
    void unCuerpoMalFormadoDaBadRequestYNoErrorInterno() throws Exception {
        User objetivo = userRepository.save(User.builder()
                .username("cuerpo-roto").email("cuerpo-roto@royalnet.com").password("hash")
                .fullName("Cuerpo Roto").role(UserRole.VIEWER).build());

        mvc.perform(patch("/api/users/" + objetivo.getId() + "/active")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":\"no-booleano\"}"))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.message").value("El cuerpo de la petición no es válido"));
    }
}
