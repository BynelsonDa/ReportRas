package com.royalnet.qareports.config;

import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.password}")
    private String adminPassword;

    @Override
    public void run(String... args) {
        if (!userRepository.existsByUsername("admin")) {
            User admin = User.builder()
                    .username("admin")
                    .email("admin@royalnet.com")
                    .password(passwordEncoder.encode(adminPassword))
                    .fullName("Administrador de Infraestructura")
                    .role(UserRole.INFRA)
                    .active(true)
                    .build();
            userRepository.save(admin);
            log.info("Usuario admin creado — user: admin, rol: INFRA (contraseña tomada de ADMIN_PASSWORD)");
        }
    }
}
