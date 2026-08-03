package com.royalnet.qareports.entity;

import com.royalnet.qareports.enums.UserRole;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserBuilderTest {

    @Test
    void unUsuarioNuevoNaceActivo() {
        // Sin @Builder.Default, Lombok ignora el inicializador `= true` del campo
        // y todo usuario creado por el builder nacía dado de baja, sin poder entrar.
        User user = User.builder()
                .username("nuevo")
                .email("nuevo@royalnet.com")
                .password("hash")
                .fullName("Usuario Nuevo")
                .role(UserRole.QA_ANALYST)
                .build();

        assertThat(user.isActive()).isTrue();
    }
}
