package com.royalnet.qareports.config;

import com.royalnet.qareports.TestSupport;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestSupport.class)
class DataInitializerTest {

    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Value("${app.admin.password}") private String adminPassword;

    @Test
    void elAdminSeSiembraConLaPasswordConfigurada() {
        User admin = userRepository.findByUsername("admin").orElseThrow();

        assertThat(passwordEncoder.matches(adminPassword, admin.getPassword())).isTrue();
    }

    @Test
    void elAdminSeSiembraConRolInfra() {
        User admin = userRepository.findByUsername("admin").orElseThrow();

        assertThat(admin.getRole()).isEqualTo(UserRole.INFRA);
        assertThat(admin.isActive()).isTrue();
    }
}
