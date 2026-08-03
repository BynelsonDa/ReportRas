package com.royalnet.qareports.security;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;



import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestSupport.class)
class JwtAuthFilterTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserRepository userRepository;
    @Autowired private UserDetailsService userDetailsService;
    @Autowired private JwtUtils jwtUtils;

    /** Siembra un usuario y devuelve un JWT válido para él. */
    private String tokenDe(String username, UserRole rol, boolean activo) {
        userRepository.save(User.builder()
                .username(username)
                .email(username + "@royalnet.com")
                .password("hash-irrelevante")
                .fullName("Usuario " + username)
                .role(rol)
                .active(activo)
                .build());
        return jwtUtils.generateToken(userDetailsService.loadUserByUsername(username));
    }

    @Test
    void unTokenDeUsuarioActivoDaAcceso() throws Exception {
        mvc.perform(get("/api/runs/stats")
                        .header("Authorization", "Bearer " + tokenDe("activo-jwt", UserRole.QA_LEAD, true)))
           .andExpect(status().isOk());
    }

    @Test
    void unTokenDeUsuarioDesactivadoQuedaRechazado() throws Exception {
        // El token es criptográficamente válido y no venció: lo que lo frena es
        // que la cuenta está dada de baja. Sin esto, desactivar a alguien no
        // tendría efecto hasta 24 h después.
        //
        // 401 y no 403: el filtro no llega a poblar el SecurityContext, así que
        // la petición queda anónima y la resuelve el authenticationEntryPoint de
        // SecurityConfig. El código exacto importa porque el panel vuelve al
        // login solo con 401; con 403 la sesión muerta se quedaba pegada.
        mvc.perform(get("/api/runs/stats")
                        .header("Authorization", "Bearer " + tokenDe("baja-jwt", UserRole.QA_LEAD, false)))
           .andExpect(status().isUnauthorized());
    }
}
