package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
import com.royalnet.qareports.exception.ResourceNotFoundException;
import com.royalnet.qareports.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Gestión de usuarios del panel. El acceso está restringido a INFRA en
 * SecurityConfig; acá no se repite el chequeo de rol.
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @GetMapping
    public ResponseEntity<ApiResponse<List<UserResponse>>> listar() {
        List<UserResponse> usuarios = userRepository.findAll().stream()
                .map(UserController::toResponse)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(usuarios));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<UserResponse>> crear(@Valid @RequestBody CreateUserRequest req) {
        if (userRepository.existsByUsername(req.getUsername()))
            throw new BadRequestException("El nombre de usuario ya existe");
        if (userRepository.existsByEmail(req.getEmail()))
            throw new BadRequestException("El email ya está registrado");

        User user = User.builder()
                .username(req.getUsername())
                .email(req.getEmail())
                .password(passwordEncoder.encode(req.getPassword()))
                .fullName(req.getFullName())
                .role(req.getRole() != null ? req.getRole() : UserRole.QA_ANALYST)
                .build();

        return ResponseEntity.ok(ApiResponse.ok("Usuario creado correctamente",
                toResponse(userRepository.save(user))));
    }

    @PatchMapping("/{id}/active")
    public ResponseEntity<ApiResponse<UserResponse>> cambiarActivo(
            @PathVariable Long id,
            @Valid @RequestBody SetActiveRequest req,
            Authentication auth) {

        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado: " + id));

        // Darse de baja a uno mismo dejaría al administrador afuera del panel, sin
        // otra forma de volver a entrar que un UPDATE contra la base de producción.
        if (!req.getActive() && user.getUsername().equals(auth.getName()))
            throw new BadRequestException("No podés desactivar tu propio usuario");

        user.setActive(req.getActive());
        return ResponseEntity.ok(ApiResponse.ok("Usuario actualizado",
                toResponse(userRepository.save(user))));
    }

    private static UserResponse toResponse(User u) {
        return UserResponse.builder()
                .id(u.getId())
                .username(u.getUsername())
                .email(u.getEmail())
                .fullName(u.getFullName())
                .role(u.getRole())
                .active(u.isActive())
                .createdAt(u.getCreatedAt())
                .build();
    }
}
