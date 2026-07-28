package com.royalnet.qareports.config;

import com.royalnet.qareports.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Value("${cors.allowed-origins}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Solo el login es público; el alta de usuarios la hace el QA_LEAD.
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/register").hasRole("QA_LEAD")
                // Ingesta desde los escritorios RunQA
                .requestMatchers(HttpMethod.POST, "/api/runs").hasAnyRole("QA_LEAD", "QA_ANALYST")
                .requestMatchers(HttpMethod.POST, "/api/sync/**").hasAnyRole("QA_LEAD", "QA_ANALYST")
                // Solo QA_LEAD puede crear/eliminar usuarios
                .requestMatchers(HttpMethod.POST, "/api/users/**").hasRole("QA_LEAD")
                .requestMatchers(HttpMethod.DELETE, "/api/users/**").hasRole("QA_LEAD")
                // Todos los autenticados pueden ver módulos
                .requestMatchers(HttpMethod.GET, "/api/modules/**").authenticated()
                // Crear/modificar módulos: QA_LEAD y QA_ANALYST
                .requestMatchers(HttpMethod.POST, "/api/modules/**").hasAnyRole("QA_LEAD", "QA_ANALYST")
                .requestMatchers(HttpMethod.PUT, "/api/modules/**").hasAnyRole("QA_LEAD", "QA_ANALYST")
                .requestMatchers(HttpMethod.PATCH, "/api/modules/**").hasAnyRole("QA_LEAD", "QA_ANALYST")
                // Eliminar módulos: solo QA_LEAD
                .requestMatchers(HttpMethod.DELETE, "/api/modules/**").hasRole("QA_LEAD")
                // Archivos
                .requestMatchers(HttpMethod.POST, "/api/modules/*/files").hasAnyRole("QA_LEAD", "QA_ANALYST")
                .requestMatchers(HttpMethod.DELETE, "/api/modules/*/files/**").hasRole("QA_LEAD")
                // Estadísticas: todos los autenticados
                .requestMatchers("/api/stats/**").authenticated()
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.asList(allowedOrigins.split(",")));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
