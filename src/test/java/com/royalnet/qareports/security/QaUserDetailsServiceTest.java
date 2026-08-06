package com.royalnet.qareports.security;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
class QaUserDetailsServiceTest {

    @Autowired private UserDetailsService userDetailsService;
    @Autowired private UserRepository userRepository;

    private void sembrar(String username, UserRole rol) {
        userRepository.save(User.builder()
                .username(username)
                .email(username + "@royalnet.com")
                .password("hash-irrelevante")
                .fullName("Usuario " + username)
                .role(rol)
                .active(true)
                .build());
    }

    @Test
    void elUsuarioInfraRecibeLasAuthoritiesDeInfraYQa() {
        sembrar("infra-authorities", UserRole.INFRA);

        UserDetails detalles = userDetailsService.loadUserByUsername("infra-authorities");

        assertThat(detalles.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_INFRA", "ROLE_QA");
    }

    @Test
    void elQaSoloRecibeSuPropiaAuthority() {
        sembrar("qa-authorities", UserRole.QA);

        UserDetails detalles = userDetailsService.loadUserByUsername("qa-authorities");

        assertThat(detalles.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_QA");
    }
}
