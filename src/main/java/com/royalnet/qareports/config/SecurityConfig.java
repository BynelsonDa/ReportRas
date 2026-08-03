package com.royalnet.qareports.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.royalnet.qareports.dto.Dtos.ApiResponse;
import com.royalnet.qareports.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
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
    private final ObjectMapper objectMapper;

    @Value("${cors.allowed-origins}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Solo el login es público; el alta de usuarios la hace INFRA.
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                // Ingesta desde los escritorios RunQA
                .requestMatchers(HttpMethod.POST, "/api/runs").hasAnyRole("QA_LEAD", "QA_ANALYST")
                .requestMatchers(HttpMethod.POST, "/api/sync/**").hasAnyRole("QA_LEAD", "QA_ANALYST")
                // Gestión de usuarios: solo infraestructura. Cubre GET, POST y PATCH.
                .requestMatchers("/api/users/**").hasRole("INFRA")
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
            .exceptionHandling(ex -> ex.authenticationEntryPoint(sinAutenticar()))
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Sin un entry point explícito, Spring Security 6.2 usa Http403ForbiddenEntryPoint
     * y una petición sin autenticar vuelve como 403 con el cuerpo vacío. El panel
     * dispara el regreso al login solo con 401, así que el usuario al que se le dio
     * de baja veía "Error del servidor (403)." en cada pantalla y su sesión muerta
     * quedaba guardada en localStorage para siempre.
     *
     * Esto NO toca al usuario autenticado sin permisos suficientes: ese camino pasa
     * por el AccessDeniedHandler, no por acá, y sigue devolviendo 403.
     */
    private AuthenticationEntryPoint sinAutenticar() {
        return (req, res, ex) -> {
            res.setStatus(HttpStatus.UNAUTHORIZED.value());
            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
            res.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(res.getWriter(),
                    ApiResponse.error("Necesitás iniciar sesión."));
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origenesPermitidos());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    /**
     * Recorta cada origen y descarta los vacíos.
     *
     * Sin el trim, un espacio después de una coma —lo natural al escribir la lista
     * en el tablero de un PaaS— deja el origen como " https://…", que no coincide
     * con ninguna cabecera Origin real. El navegador reporta el mismo "No
     * 'Access-Control-Allow-Origin'" que si el origen no estuviera configurado, así
     * que el espacio es invisible y cuesta horas encontrarlo.
     */
    List<String> origenesPermitidos() {
        return Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origen -> !origen.isEmpty())
                .toList();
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
