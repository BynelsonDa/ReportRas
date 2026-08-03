# Rol INFRA y gestión de usuarios — Plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que el administrador de infraestructura entre con un solo usuario tanto al panel administrativo como a la ingesta de RunQA, y pueda listar, crear y activar/desactivar usuarios desde el panel.

**Architecture:** Se agrega el rol `INFRA` al enum existente y la jerarquía se resuelve expandiendo las authorities en `QaUserDetailsService` (un `INFRA` recibe `ROLE_INFRA`, `ROLE_QA_LEAD`, `ROLE_QA_ANALYST` y `ROLE_VIEWER`), no con un bean `RoleHierarchy` — Spring Security 6.2 no lo cablea solo en `authorizeHttpRequests`. La columna `role` sigue con un solo valor, así que no hay cambio de esquema, solo una migración de datos y del CHECK constraint. Un `UserController` nuevo cubre la gestión de usuarios y reemplaza a `POST /api/auth/register`.

**Tech Stack:** Java 17, Spring Boot 3.2.5 (Spring Security 6.2), JPA/Hibernate 6, PostgreSQL (H2 en tests), JUnit 5 + AssertJ + MockMvc, Lombok. Frontend: React 18 + Vite 5, sin router (el estado `tab` vive en `AppContext`), estilos inline.

## Global Constraints

- **Dos repositorios git distintos.** Backend: `ReportRas_Backe`, ya está en la rama `rol-infra` (tareas 1–5). Frontend: `Frontend_RasiReport`, está en `main` y hay que crear la rama `rol-infra` antes de la tarea 6. Nunca mezclar commits entre repos.
- **Comentarios y mensajes en español**, como todo el código existente. Los comentarios explican *por qué*, no *qué*.
- **Respuestas HTTP envueltas en `ApiResponse<T>`** (`success`, `message`, `data`). Errores vía `BadRequestException` (400) o `ResourceNotFoundException` (404); los traduce `GlobalExceptionHandler`.
- **Los DTOs son clases estáticas internas de `Dtos.java`.** No crear archivos de DTO sueltos.
- **`mvn test` debe pasar entero al final de cada tarea del backend**, no solo el test nuevo.
- **La contraseña jamás sale en una respuesta HTTP**, ni siquiera el hash BCrypt.
- El orden de declaración de las constantes de `UserRole` **es** la jerarquía. No reordenarlas.
- Spec de referencia: `docs/superpowers/specs/2026-08-03-rol-infra-y-gestion-de-usuarios-design.md`.

---

### Task 1: Rol INFRA y expansión de la jerarquía

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/enums/UserRole.java`
- Modify: `src/main/java/com/royalnet/qareports/security/JwtAuthFilter.java:56-74` (la clase `QaUserDetailsService`, al final del archivo)
- Test: `src/test/java/com/royalnet/qareports/enums/UserRoleTest.java` (crear)
- Test: `src/test/java/com/royalnet/qareports/security/QaUserDetailsServiceTest.java` (crear)

**Interfaces:**
- Consumes: nada.
- Produces: `UserRole.INFRA` (constante) y `Set<UserRole> UserRole.impliedRoles()`. Las tareas 3, 4 y 5 usan `UserRole.INFRA`.

- [ ] **Step 1: Escribir el test unitario de la jerarquía**

Crear `src/test/java/com/royalnet/qareports/enums/UserRoleTest.java`:

```java
package com.royalnet.qareports.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserRoleTest {

    @Test
    void infraHeredaTodaLaJerarquia() {
        assertThat(UserRole.INFRA.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.INFRA, UserRole.QA_LEAD,
                                           UserRole.QA_ANALYST, UserRole.VIEWER);
    }

    @Test
    void elLeadHeredaAnalistaYViewer() {
        assertThat(UserRole.QA_LEAD.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.QA_LEAD, UserRole.QA_ANALYST, UserRole.VIEWER);
    }

    @Test
    void elAnalistaHeredaViewer() {
        assertThat(UserRole.QA_ANALYST.impliedRoles())
                .containsExactlyInAnyOrder(UserRole.QA_ANALYST, UserRole.VIEWER);
    }

    @Test
    void elViewerNoHeredaNada() {
        assertThat(UserRole.VIEWER.impliedRoles()).containsExactly(UserRole.VIEWER);
    }
}
```

- [ ] **Step 2: Correr el test y verificar que falla**

Run: `mvn test -Dtest=UserRoleTest`
Expected: FAIL de compilación — `cannot find symbol: method impliedRoles()` y `variable INFRA`.

- [ ] **Step 3: Implementar `UserRole`**

Reemplazar el contenido completo de `src/main/java/com/royalnet/qareports/enums/UserRole.java`:

```java
package com.royalnet.qareports.enums;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Roles del sistema, declarados de mayor a menor alcance.
 *
 * El orden de las constantes ES la jerarquía: cada rol hereda los permisos de
 * todos los que están declarados debajo. Por eso INFRA alcanza tanto el panel
 * administrativo como la ingesta de RunQA sin necesitar una segunda cuenta.
 *
 * No reordenar las constantes: cambiaría los permisos de todo el sistema.
 */
public enum UserRole {
    INFRA,
    QA_LEAD,
    QA_ANALYST,
    VIEWER;

    /** Este rol más todos los que hereda. */
    public Set<UserRole> impliedRoles() {
        return Collections.unmodifiableSet(EnumSet.range(this, VIEWER));
    }
}
```

- [ ] **Step 4: Correr el test y verificar que pasa**

Run: `mvn test -Dtest=UserRoleTest`
Expected: PASS, 4 tests.

- [ ] **Step 5: Escribir el test de que el UserDetailsService expande las authorities**

Crear `src/test/java/com/royalnet/qareports/security/QaUserDetailsServiceTest.java`. Va en el paquete `security` a propósito: `QaUserDetailsService` es package-private.

```java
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
    void elUsuarioInfraRecibeLasAuthoritiesDeTodaLaJerarquia() {
        sembrar("infra-authorities", UserRole.INFRA);

        UserDetails detalles = userDetailsService.loadUserByUsername("infra-authorities");

        assertThat(detalles.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_INFRA", "ROLE_QA_LEAD",
                                           "ROLE_QA_ANALYST", "ROLE_VIEWER");
    }

    @Test
    void elAnalistaNoRecibeAuthoritiesDeLead() {
        sembrar("analista-authorities", UserRole.QA_ANALYST);

        UserDetails detalles = userDetailsService.loadUserByUsername("analista-authorities");

        assertThat(detalles.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_QA_ANALYST", "ROLE_VIEWER");
    }
}
```

- [ ] **Step 6: Correr el test y verificar que falla**

Run: `mvn test -Dtest=QaUserDetailsServiceTest`
Expected: FAIL en `elUsuarioInfraRecibeLasAuthoritiesDeTodaLaJerarquia` — solo llega `ROLE_INFRA`, faltan las otras tres.

- [ ] **Step 7: Expandir las authorities en `QaUserDetailsService`**

En `src/main/java/com/royalnet/qareports/security/JwtAuthFilter.java`, reemplazar el `return` del método `loadUserByUsername` (líneas 67-72):

```java
        return org.springframework.security.core.userdetails.User.builder()
                .username(user.getUsername())
                .password(user.getPassword())
                // La jerarquía se resuelve acá y no con un bean RoleHierarchy:
                // Spring Security 6.2 no lo consulta desde authorizeHttpRequests
                // (eso llegó en 6.3). Expandiendo en un solo lugar, ninguna regla
                // futura de SecurityConfig puede olvidarse de INFRA.
                .authorities(user.getRole().impliedRoles().stream()
                        .map(rol -> new SimpleGrantedAuthority("ROLE_" + rol.name()))
                        .toList())
                .accountLocked(!user.isActive())
                .build();
```

Borrar el import `java.util.List` de la línea 21: ya no queda ninguna referencia.

- [ ] **Step 8: Correr los tests y verificar que pasan**

Run: `mvn test -Dtest=QaUserDetailsServiceTest`
Expected: PASS, 2 tests.

- [ ] **Step 9: Correr la suite completa**

Run: `mvn test`
Expected: PASS. Ningún test existente debe romperse — `QA_LEAD` ya figuraba explícitamente en toda regla donde figura `QA_ANALYST`, así que heredar no le cambia el acceso a nada.

- [ ] **Step 10: Commit**

```bash
git add src/main/java/com/royalnet/qareports/enums/UserRole.java \
        src/main/java/com/royalnet/qareports/security/JwtAuthFilter.java \
        src/test/java/com/royalnet/qareports/enums/UserRoleTest.java \
        src/test/java/com/royalnet/qareports/security/QaUserDetailsServiceTest.java
git commit -m "feat(roles): rol INFRA que hereda los permisos de toda la jerarquía"
```

---

### Task 2: Un token de usuario desactivado deja de servir

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/security/JwtAuthFilter.java:30-43` (el método `doFilterInternal`)
- Test: `src/test/java/com/royalnet/qareports/security/JwtAuthFilterTest.java` (crear)

**Interfaces:**
- Consumes: `UserRole` de la tarea 1.
- Produces: nada que consuman otras tareas. Es un arreglo de seguridad autocontenido, pero la tarea 4 (desactivar usuarios) depende de él para no mentir.

**Contexto:** hoy el filtro arma el `Authentication` directamente desde el `UserDetails` sin correr los checks de cuenta. `QaUserDetailsService` ya marca `accountLocked(!active)` y el login lo respeta, pero un token ya emitido sigue funcionando hasta 24 h después de la baja.

- [ ] **Step 1: Escribir el test**

Crear `src/test/java/com/royalnet/qareports/security/JwtAuthFilterTest.java`:

```java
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
    private String tokenDe(String username, boolean activo) {
        userRepository.save(User.builder()
                .username(username)
                .email(username + "@royalnet.com")
                .password("hash-irrelevante")
                .fullName("Usuario " + username)
                .role(UserRole.QA_LEAD)
                .active(activo)
                .build());
        return jwtUtils.generateToken(userDetailsService.loadUserByUsername(username));
    }

    @Test
    void unTokenDeUsuarioActivoDaAcceso() throws Exception {
        mvc.perform(get("/api/runs/stats").header("Authorization", "Bearer " + tokenDe("activo-jwt", true)))
           .andExpect(status().isOk());
    }

    @Test
    void unTokenDeUsuarioDesactivadoQuedaRechazado() throws Exception {
        // El token es criptográficamente válido y no venció: lo que lo frena es
        // que la cuenta está dada de baja. Sin esto, desactivar a alguien no
        // tendría efecto hasta 24 h después.
        mvc.perform(get("/api/runs/stats").header("Authorization", "Bearer " + tokenDe("baja-jwt", false)))
           .andExpect(status().is4xxClientError());
    }
}
```

- [ ] **Step 2: Correr el test y verificar que falla**

Run: `mvn test -Dtest=JwtAuthFilterTest`
Expected: `unTokenDeUsuarioActivoDaAcceso` PASA; `unTokenDeUsuarioDesactivadoQuedaRechazado` FALLA con 200 en lugar de 4xx.

- [ ] **Step 3: Chequear el estado de la cuenta en el filtro**

En `src/main/java/com/royalnet/qareports/security/JwtAuthFilter.java`, reemplazar el método `doFilterInternal` (líneas 30-43) y agregar el helper debajo:

```java
    @Override
    protected void doFilterInternal(HttpServletRequest req,
                                    HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        String token = parseJwt(req);
        if (token != null && jwtUtils.validateToken(token)) {
            String username = jwtUtils.getUsernameFromToken(token);
            UserDetails user = userDetailsService.loadUserByUsername(username);
            // Los checks de cuenta los corre el DaoAuthenticationProvider durante
            // el login, y este filtro no pasa por ahí. Sin repetirlos, dar de baja
            // a alguien no surtiría efecto hasta que venza su token: 24 horas.
            if (cuentaHabilitada(user)) {
                var auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(req));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        chain.doFilter(req, res);
    }

    private boolean cuentaHabilitada(UserDetails user) {
        try {
            accountStatusChecker.check(user);
            return true;
        } catch (AccountStatusException e) {
            logger.debug("Token rechazado por estado de la cuenta: " + e.getMessage());
            return false;
        }
    }
```

Agregar el campo justo debajo de `private final UserDetailsService userDetailsService;` (línea 28). Lombok `@RequiredArgsConstructor` no lo mete en el constructor porque tiene inicializador:

```java
    private final UserDetailsChecker accountStatusChecker = new AccountStatusUserDetailsChecker();
```

Agregar estos imports:

```java
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.core.userdetails.UserDetailsChecker;
```

Nota: `logger` es el campo protegido que `OncePerRequestFilter` hereda de `GenericFilterBean`; no hace falta declararlo.

- [ ] **Step 4: Correr los tests y verificar que pasan**

Run: `mvn test -Dtest=JwtAuthFilterTest`
Expected: PASS, 2 tests.

- [ ] **Step 5: Correr la suite completa**

Run: `mvn test`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/royalnet/qareports/security/JwtAuthFilter.java \
        src/test/java/com/royalnet/qareports/security/JwtAuthFilterTest.java
git commit -m "fix(security): un token de usuario desactivado deja de dar acceso"
```

---

### Task 3: `UserController` — listar y crear usuarios

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/entity/User.java:35-36`
- Modify: `src/main/java/com/royalnet/qareports/dto/Dtos.java:27-34` (reemplazar `RegisterRequest`)
- Create: `src/main/java/com/royalnet/qareports/controller/UserController.java`
- Modify: `src/main/java/com/royalnet/qareports/controller/AuthController.java` (borrar `register`)
- Modify: `src/main/java/com/royalnet/qareports/config/SecurityConfig.java:48,53-54`
- Test: `src/test/java/com/royalnet/qareports/controller/UserControllerTest.java` (crear)
- Test: `src/test/java/com/royalnet/qareports/security/SecurityRulesTest.java:26-50` (reescribir esos tests)

**Interfaces:**
- Consumes: `UserRole.INFRA` de la tarea 1.
- Produces:
  - `Dtos.CreateUserRequest` — campos `username`, `email`, `password`, `fullName`, `role`.
  - `Dtos.UserResponse` — campos `id` (Long), `username`, `email`, `fullName`, `role` (UserRole), `active` (boolean), `createdAt` (LocalDateTime).
  - `UserController.toResponse(User)` — `private static`, lo reutiliza la tarea 4.
  - `GET /api/users` → `ApiResponse<List<UserResponse>>`; `POST /api/users` → `ApiResponse<UserResponse>`.

**Bug preexistente que se arregla acá:** `User` declara `private boolean active = true;` pero Lombok `@Builder` **ignora los inicializadores de campo** sin `@Builder.Default`. `DataInitializer` se salva porque pone `.active(true)` explícito; `AuthController.register` no, así que todo usuario creado por esa API quedaba inactivo y no podía iniciar sesión.

- [ ] **Step 1: Escribir el test del bug de `@Builder.Default`**

Crear `src/test/java/com/royalnet/qareports/entity/UserBuilderTest.java`:

```java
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
```

- [ ] **Step 2: Correr el test y verificar que falla**

Run: `mvn test -Dtest=UserBuilderTest`
Expected: FAIL — `Expecting value to be true but was false`.

- [ ] **Step 3: Arreglar `User.active`**

En `src/main/java/com/royalnet/qareports/entity/User.java`, reemplazar las líneas 35-36:

```java
    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;
```

- [ ] **Step 4: Correr el test y verificar que pasa**

Run: `mvn test -Dtest=UserBuilderTest`
Expected: PASS.

- [ ] **Step 5: Escribir el test del controlador**

Crear `src/test/java/com/royalnet/qareports/controller/UserControllerTest.java`:

```java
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
}
```

- [ ] **Step 6: Correr el test y verificar que falla**

Run: `mvn test -Dtest=UserControllerTest`
Expected: FAIL — 403/404 en todos, `/api/users` no existe todavía.

- [ ] **Step 7: Reemplazar `RegisterRequest` por los DTOs nuevos**

En `src/main/java/com/royalnet/qareports/dto/Dtos.java`, reemplazar el bloque de `RegisterRequest` (líneas 27-34) por:

```java
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class CreateUserRequest {
        @NotBlank @Size(min=3, max=50) private String username;
        @NotBlank @Email                private String email;
        @NotBlank @Size(min=8)          private String password;
        @NotBlank @Size(max=100)        private String fullName;
        private UserRole role;
    }

    /** Vista de un usuario hacia afuera. Nunca lleva la contraseña, ni su hash. */
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class UserResponse {
        private Long id;
        private String username;
        private String email;
        private String fullName;
        private UserRole role;
        private boolean active;
        private LocalDateTime createdAt;
    }
```

`LocalDateTime` ya está importado (línea 13).

- [ ] **Step 8: Crear el `UserController`**

Crear `src/main/java/com/royalnet/qareports/controller/UserController.java`:

```java
package com.royalnet.qareports.controller;

import com.royalnet.qareports.dto.Dtos.*;
import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.enums.UserRole;
import com.royalnet.qareports.exception.BadRequestException;
import com.royalnet.qareports.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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
```

- [ ] **Step 9: Borrar `POST /api/auth/register`**

En `src/main/java/com/royalnet/qareports/controller/AuthController.java`, borrar el método `register` completo (líneas 47-64) y estos imports, que quedan sin uso: `com.royalnet.qareports.entity.User` no (lo usa `login`), pero sí `com.royalnet.qareports.enums.UserRole`, `com.royalnet.qareports.exception.BadRequestException` y el campo `private final PasswordEncoder passwordEncoder;` con su import.

El archivo queda con un único método `login` y los campos `authManager`, `userRepository`, `jwtUtils`, `userDetailsService`.

- [ ] **Step 10: Actualizar `SecurityConfig`**

En `src/main/java/com/royalnet/qareports/config/SecurityConfig.java`, borrar la línea 48 (`/api/auth/register`) y reemplazar las líneas 52-54 (el comentario y las dos reglas de `/api/users/**`) por:

```java
                // Gestión de usuarios: solo infraestructura. Cubre GET, POST y PATCH.
                .requestMatchers("/api/users/**").hasRole("INFRA")
```

Actualizar también el comentario de la línea 45, que quedó desactualizado:

```java
                // Solo el login es público; el alta de usuarios la hace INFRA.
```

- [ ] **Step 11: Correr el test y verificar que pasa**

Run: `mvn test -Dtest=UserControllerTest`
Expected: PASS, 5 tests.

- [ ] **Step 12: Actualizar `SecurityRulesTest`**

En `src/test/java/com/royalnet/qareports/security/SecurityRulesTest.java`, reemplazar la constante y los tres tests de registro (líneas 26-50) por:

```java
    private static final String NUEVO_USUARIO = """
        {"username":"nuevo","email":"n@royalnet.com","password":"Password1!","fullName":"Nuevo QA"}
        """;

    // Anónimo: sin authenticationEntryPoint explícito en SecurityConfig, Spring puede
    // responder 401 o 403. Lo que se verifica es que quede rechazado, no el código exacto.
    @Test
    void elAltaAnonimaDeUsuariosQuedaRechazada() throws Exception {
        mvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(NUEVO_USUARIO))
           .andExpect(status().is4xxClientError());
    }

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
```

- [ ] **Step 13: Correr la suite completa**

Run: `mvn test`
Expected: PASS. Si `infraGestionaUsuariosYTambienIngiereCorridasDeRunQa` devuelve algo distinto de 400 en `/api/runs`, ajustar la aserción al código real que devuelve la validación del cuerpo — lo que **no** puede devolver es 403.

- [ ] **Step 14: Commit**

```bash
git add src/main/java/com/royalnet/qareports/ src/test/java/com/royalnet/qareports/
git commit -m "feat(users): API de listado y alta de usuarios restringida a INFRA

Reemplaza POST /api/auth/register, que además creaba usuarios inactivos:
Lombok @Builder ignoraba el inicializador del campo `active` por no tener
@Builder.Default, así que nadie creado por esa API podía iniciar sesión."
```

---

### Task 4: Activar y desactivar usuarios

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/dto/Dtos.java` (agregar `SetActiveRequest` después de `UserResponse`)
- Modify: `src/main/java/com/royalnet/qareports/controller/UserController.java`
- Test: `src/test/java/com/royalnet/qareports/controller/UserControllerTest.java` (agregar tests)

**Interfaces:**
- Consumes: `Dtos.UserResponse`, `UserController.toResponse(User)` de la tarea 3; el chequeo de cuenta del filtro, de la tarea 2.
- Produces: `PATCH /api/users/{id}/active` → `ApiResponse<UserResponse>`; cuerpo `{"active": <boolean>}`. La tarea 7 lo consume.

- [ ] **Step 1: Escribir los tests**

Agregar al final de `src/test/java/com/royalnet/qareports/controller/UserControllerTest.java`, antes de la llave de cierre:

```java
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
```

Agregar el import estático que falta, junto a los `get` y `post` que ya están:

```java
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
```

- [ ] **Step 2: Correr los tests y verificar que fallan**

Run: `mvn test -Dtest=UserControllerTest`
Expected: los 4 nuevos FALLAN con 405 Method Not Allowed o 404; los 5 de la tarea 3 siguen pasando.

- [ ] **Step 3: Agregar el DTO**

En `src/main/java/com/royalnet/qareports/dto/Dtos.java`, justo después de la clase `UserResponse`:

```java
    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class SetActiveRequest {
        @NotNull private Boolean active;
    }
```

`@NotNull` entra por el import comodín `jakarta.validation.constraints.*` de la línea 6.

- [ ] **Step 4: Agregar el endpoint**

En `src/main/java/com/royalnet/qareports/controller/UserController.java`, agregar el método justo antes de `toResponse`:

```java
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
```

Agregar estos imports:

```java
import com.royalnet.qareports.exception.ResourceNotFoundException;
import org.springframework.security.core.Authentication;
```

- [ ] **Step 5: Correr los tests y verificar que pasan**

Run: `mvn test -Dtest=UserControllerTest`
Expected: PASS, 9 tests.

- [ ] **Step 6: Correr la suite completa**

Run: `mvn test`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add src/main/java/com/royalnet/qareports/dto/Dtos.java \
        src/main/java/com/royalnet/qareports/controller/UserController.java \
        src/test/java/com/royalnet/qareports/controller/UserControllerTest.java
git commit -m "feat(users): activar y desactivar usuarios, sin poder darse de baja a uno mismo"
```

---

### Task 5: Semilla en INFRA y migración de la base desplegada

**Files:**
- Modify: `src/main/java/com/royalnet/qareports/config/DataInitializer.java:32,36`
- Create: `migrations/2026-08-03-rol-infra.sql`
- Modify: `CLAUDE.md` (las secciones "Required environment variables" y "Security model")
- Test: `src/test/java/com/royalnet/qareports/config/DataInitializerTest.java`

**Interfaces:**
- Consumes: `UserRole.INFRA` de la tarea 1.
- Produces: nada para otras tareas. Cierra el backend.

- [ ] **Step 1: Escribir el test**

En `src/test/java/com/royalnet/qareports/config/DataInitializerTest.java`, agregar el test y el import de `UserRole`:

```java
import com.royalnet.qareports.enums.UserRole;
```

```java
    @Test
    void elAdminSeSiembraConRolInfra() {
        User admin = userRepository.findByUsername("admin").orElseThrow();

        assertThat(admin.getRole()).isEqualTo(UserRole.INFRA);
        assertThat(admin.isActive()).isTrue();
    }
```

- [ ] **Step 2: Correr el test y verificar que falla**

Run: `mvn test -Dtest=DataInitializerTest`
Expected: FAIL — `expected: INFRA but was: QA_LEAD`.

- [ ] **Step 3: Sembrar `admin` como INFRA**

En `src/main/java/com/royalnet/qareports/config/DataInitializer.java`, reemplazar las líneas 31-32 y 36:

```java
                    .fullName("Administrador de Infraestructura")
                    .role(UserRole.INFRA)
```

```java
            log.info("Usuario admin creado — user: admin, rol: INFRA (contraseña tomada de ADMIN_PASSWORD)");
```

- [ ] **Step 4: Correr el test y verificar que pasa**

Run: `mvn test -Dtest=DataInitializerTest`
Expected: PASS, 2 tests.

- [ ] **Step 5: Escribir la migración**

Crear `migrations/2026-08-03-rol-infra.sql`:

```sql
-- =============================================================================
-- Migración: rol INFRA (2026-08-03)
-- =============================================================================
-- CORRER ESTO UNA VEZ contra la base PostgreSQL de producción ANTES de desplegar
-- el rol INFRA. No hay Flyway/Liquibase en el proyecto, así que NO se ejecuta
-- solo: es un paso manual de despliegue.
--
-- Por qué es obligatorio:
--   Hibernate 6 genera un CHECK constraint para los enums @Enumerated(STRING):
--   check (role in ('QA_LEAD','QA_ANALYST','VIEWER')). `ddl-auto: update` NO
--   altera ese constraint en una base existente, así que sin este script el
--   UPDATE de abajo —y cualquier alta de un usuario INFRA desde el panel—
--   falla con violación de integridad.
--
-- En una base de desarrollo que se pueda recrear no hace falta: la entidad ya
-- declara INFRA y Hibernate genera el constraint correcto desde cero.
-- =============================================================================

BEGIN;

-- 1) Sacar el CHECK viejo de `role`. El nombre lo autogenera Hibernate, así que
--    se lo busca por catálogo en vez de asumirlo. Si no existe, no hace nada.
DO $$
DECLARE
    nombre_constraint text;
BEGIN
    SELECT con.conname INTO nombre_constraint
      FROM pg_constraint con
      JOIN pg_class     rel ON rel.oid = con.conrelid
      JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
     WHERE rel.relname = 'users'
       AND nsp.nspname = current_schema()
       AND con.contype = 'c'
       AND pg_get_constraintdef(con.oid) ILIKE '%role%'
     LIMIT 1;

    IF nombre_constraint IS NOT NULL THEN
        EXECUTE format('ALTER TABLE users DROP CONSTRAINT %I', nombre_constraint);
    END IF;
END $$;

-- 2) Recrearlo con INFRA incluido, y con nombre fijo para que la próxima vez
--    no haya que adivinarlo.
ALTER TABLE users
  ADD CONSTRAINT users_role_check
  CHECK (role IN ('INFRA', 'QA_LEAD', 'QA_ANALYST', 'VIEWER'));

-- 3) Promover al administrador existente. Es el usuario que siembra
--    DataInitializer en el primer arranque.
UPDATE users SET role = 'INFRA' WHERE username = 'admin';

COMMIT;

-- Verificación posterior obligatoria:
--   SELECT username, role, active FROM users WHERE username = 'admin';
--     -- role debe decir INFRA y active debe ser true
--
--   SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
--    WHERE conrelid = 'users'::regclass AND contype = 'c';
--     -- debe listar users_role_check incluyendo 'INFRA'
```

- [ ] **Step 6: Verificar la migración a mano contra la base desplegada**

Esto **no** lo cubre ningún test automático: los tests corren sobre H2 con
`ddl-auto: create-drop`, donde el constraint se genera correcto desde cero.

Antes de correrla en Render, inspeccionar el estado real:

```sql
SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint
 WHERE conrelid = 'users'::regclass AND contype = 'c';
```

- Si aparece un CHECK sobre `role` sin `'INFRA'`: la migración es obligatoria.
- Si no aparece ninguno: la migración igual sirve — agrega el constraint correcto.

Correr el script, y después las dos consultas de verificación del pie del archivo.

- [ ] **Step 7: Actualizar `CLAUDE.md`**

En la sección de variables de entorno, reemplazar la línea que dice que
`DataInitializer` siembra un admin con rol `QA_LEAD`:

```markdown
On first run, `DataInitializer` seeds an admin user with username `admin`, role
`INFRA`, and the password from the `ADMIN_PASSWORD` env var.
```

En "Security model", reemplazar la lista de roles por:

```markdown
JWT stateless auth. `JwtAuthFilter` validates the `Authorization: Bearer <token>`
header on every request and rejects tokens of deactivated accounts. Roles are
hierarchical — `QaUserDetailsService` expands a user's single `role` into all the
authorities it implies (`UserRole.impliedRoles()`), so a rule written for
`QA_LEAD` also admits `INFRA`:

- `INFRA` — infrastructure admin. Everything `QA_LEAD` can do, plus user
  management under `/api/users/**`.
- `QA_LEAD` — full QA access including DELETE.
- `QA_ANALYST` — can create/update modules, upload files, and ingest RunQA runs.
- `VIEWER` — read-only.

Note: `@WithMockUser(roles = {"INFRA"})` in tests does NOT go through
`QaUserDetailsService`, so it does not expand. Tests must list every role
explicitly.
```

En "Domain model", reemplazar la línea de `User`:

```markdown
- **`User`** — authentication principal. Single `role` column; the hierarchy is
  resolved at authentication time, not in the database.
```

- [ ] **Step 8: Correr la suite completa**

Run: `mvn test`
Expected: PASS, todo.

- [ ] **Step 9: Commit**

```bash
git add src/main/java/com/royalnet/qareports/config/DataInitializer.java \
        src/test/java/com/royalnet/qareports/config/DataInitializerTest.java \
        migrations/2026-08-03-rol-infra.sql CLAUDE.md
git commit -m "feat(despliegue): sembrar admin como INFRA y migrar la base existente"
```

---

### Task 6: Regla de acceso al panel en el frontend

**Files (repo `Frontend_RasiReport`):**
- Modify: `package.json`
- Create: `src/auth/access.js`
- Create: `src/auth/access.test.js`
- Modify: `src/screens/LoginScreen.jsx:7,72-76`
- Modify: `src/components/Sidebar.jsx:1-3,49`

**Interfaces:**
- Consumes: el campo `role` de `AuthResponse`, que no cambió (sigue siendo un solo valor).
- Produces: `puedeEntrarAlPanel(rol)`, `puedeGestionarUsuarios(rol)` y `etiquetaDeRol(rol)` desde `src/auth/access.js`. La tarea 7 usa las dos últimas.

**Nota sobre el harness de tests:** el repo no tiene ninguna infraestructura de tests. Se agrega **solo `vitest`** (una devDependency, sin jsdom ni testing-library) para cubrir la regla de acceso, que es lógica pura y es lo único con peso de seguridad. Los componentes React siguen sin tests, igual que el resto del repo. Es una adición deliberada y chica, no una reestructuración.

- [ ] **Step 1: Crear la rama**

```bash
cd Frontend_RasiReport
git checkout -b rol-infra
```

- [ ] **Step 2: Instalar vitest y agregar el script**

```bash
npm install --save-dev vitest@^2.1.0
```

En `package.json`, agregar a `"scripts"`:

```json
    "test": "vitest run"
```

- [ ] **Step 3: Escribir el test**

Crear `src/auth/access.test.js`:

```js
import { describe, it, expect } from 'vitest';
import { puedeEntrarAlPanel, puedeGestionarUsuarios, etiquetaDeRol } from './access.js';

describe('puedeEntrarAlPanel', () => {
  it('deja entrar a infraestructura y al líder de QA', () => {
    expect(puedeEntrarAlPanel('INFRA')).toBe(true);
    expect(puedeEntrarAlPanel('QA_LEAD')).toBe(true);
  });

  it('no deja entrar al analista ni al usuario de consulta', () => {
    expect(puedeEntrarAlPanel('QA_ANALYST')).toBe(false);
    expect(puedeEntrarAlPanel('VIEWER')).toBe(false);
  });

  it('no deja entrar con un rol ausente o desconocido', () => {
    expect(puedeEntrarAlPanel(undefined)).toBe(false);
    expect(puedeEntrarAlPanel(null)).toBe(false);
    expect(puedeEntrarAlPanel('LO_QUE_SEA')).toBe(false);
  });
});

describe('puedeGestionarUsuarios', () => {
  it('solo infraestructura gestiona usuarios', () => {
    expect(puedeGestionarUsuarios('INFRA')).toBe(true);
    expect(puedeGestionarUsuarios('QA_LEAD')).toBe(false);
    expect(puedeGestionarUsuarios('QA_ANALYST')).toBe(false);
    expect(puedeGestionarUsuarios(undefined)).toBe(false);
  });
});

describe('etiquetaDeRol', () => {
  it('traduce cada rol a su nombre en español', () => {
    expect(etiquetaDeRol('INFRA')).toBe('Infraestructura');
    expect(etiquetaDeRol('QA_LEAD')).toBe('Líder de QA');
    expect(etiquetaDeRol('QA_ANALYST')).toBe('Analista de QA');
    expect(etiquetaDeRol('VIEWER')).toBe('Consulta');
  });

  it('devuelve vacío para un rol desconocido', () => {
    expect(etiquetaDeRol('LO_QUE_SEA')).toBe('');
    expect(etiquetaDeRol(undefined)).toBe('');
  });
});
```

- [ ] **Step 4: Correr el test y verificar que falla**

Run: `npm test`
Expected: FAIL — no se puede resolver `./access.js`.

- [ ] **Step 5: Implementar la regla**

Crear `src/auth/access.js`:

```js
// Quién llega al panel. La autorización real la hace el backend; esto existe
// para cortar en el login y no dejar entrar a alguien que después vería todas
// las pantallas fallando con 403 y parecería un error del sistema.
//
// INFRA hereda los permisos del líder de QA en el backend, así que ve lo mismo
// más la gestión de usuarios.
const ROLES_DEL_PANEL = ['INFRA', 'QA_LEAD'];

const ETIQUETAS = {
  INFRA: 'Infraestructura',
  QA_LEAD: 'Líder de QA',
  QA_ANALYST: 'Analista de QA',
  VIEWER: 'Consulta',
};

export const puedeEntrarAlPanel = (rol) => ROLES_DEL_PANEL.includes(rol);

export const puedeGestionarUsuarios = (rol) => rol === 'INFRA';

export const etiquetaDeRol = (rol) => ETIQUETAS[rol] || '';
```

- [ ] **Step 6: Correr el test y verificar que pasa**

Run: `npm test`
Expected: PASS, 6 tests.

- [ ] **Step 7: Usar la regla en el login**

En `src/screens/LoginScreen.jsx`, agregar el import debajo de la línea 7:

```js
import { puedeEntrarAlPanel } from '../auth/access.js';
```

y reemplazar las líneas 70-76:

```js
      // Cortar acá y no en cada pantalla: un analista que entra bien vería todo
      // fallando con 403 y parecería un error del sistema.
      if (!puedeEntrarAlPanel(sesion.role)) {
        setError('Este panel es solo para el líder de QA o infraestructura. Tu usuario no tiene ese permiso.');
        clearSession();
        return;
      }
```

- [ ] **Step 8: Mostrar el rol real en el Sidebar**

En `src/components/Sidebar.jsx`, agregar el import debajo de la línea 4:

```js
import { etiquetaDeRol } from '../auth/access.js';
```

y reemplazar la línea 49, que tiene "Líder de QA" hardcodeado y le mentiría al usuario de infraestructura:

```jsx
          <div style={{ fontSize: 10.5, color: 'rgba(255,255,255,.52)' }}>{etiquetaDeRol(session?.role)}</div>
```

- [ ] **Step 9: Verificar que el build sigue en pie**

Run: `npm run build`
Expected: build exitoso, sin errores de importación.

- [ ] **Step 10: Commit**

```bash
git add package.json package-lock.json src/auth/ src/screens/LoginScreen.jsx src/components/Sidebar.jsx
git commit -m "feat(acceso): infraestructura entra al panel, y el rol deja de estar hardcodeado"
```

---

### Task 7: Pantalla de gestión de usuarios

**Files (repo `Frontend_RasiReport`):**
- Create: `src/api/users.js`
- Create: `src/screens/UsersTab.jsx`
- Modify: `src/components/Sidebar.jsx:9-16`
- Modify: `src/screens/MainApp.jsx:5-6,16-17`

**Interfaces:**
- Consumes: `puedeGestionarUsuarios` de la tarea 6; `GET /api/users`, `POST /api/users` de la tarea 3; `PATCH /api/users/{id}/active` de la tarea 4.
- Produces: la pestaña `'users'` del estado `tab` de `AppContext`.

**Nota:** `apiFetch` ya devuelve `body.data` desanidado y lanza `ApiError` con el `message` del backend, así que la pantalla no toca `success` ni `data`.

- [ ] **Step 1: Crear el cliente de la API**

Crear `src/api/users.js`, con la misma forma que `src/api/runs.js`:

```js
import { apiFetch } from './client.js';

export function listUsers() {
  return apiFetch('/api/users');
}

export function createUser({ username, email, password, fullName, role }) {
  return apiFetch('/api/users', {
    method: 'POST',
    body: JSON.stringify({ username, email, password, fullName, role }),
  });
}

export function setUserActive(id, active) {
  return apiFetch(`/api/users/${id}/active`, {
    method: 'PATCH',
    body: JSON.stringify({ active }),
  });
}
```

- [ ] **Step 2: Crear la pantalla**

Crear `src/screens/UsersTab.jsx`:

```jsx
import { useEffect, useState } from 'react';
import { listUsers, createUser, setUserActive } from '../api/users.js';
import { etiquetaDeRol } from '../auth/access.js';
import { C, FONT, btnPrimary, btnGhost, lbl } from '../theme.js';

const celdas = '1fr 1.4fr 1.2fr 130px 110px 100px';

const ROLES = ['INFRA', 'QA_LEAD', 'QA_ANALYST', 'VIEWER'];

const FORM_VACIO = { username: '', email: '', password: '', fullName: '', role: 'QA_ANALYST' };

const campo = {
  width: '100%', padding: '8px 10px', border: `1px solid ${C.border}`, borderRadius: 6,
  fontSize: 13, fontFamily: FONT, color: C.text, background: '#fff', outline: 'none',
};

function formatearFecha(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleDateString('es-CO', { day: '2-digit', month: '2-digit', year: 'numeric' });
}

export default function UsersTab() {
  const [usuarios, setUsuarios] = useState(null);
  const [cargando, setCargando] = useState(true);
  const [error, setError] = useState('');
  const [recarga, setRecarga] = useState(0);

  const [form, setForm] = useState(FORM_VACIO);
  const [guardando, setGuardando] = useState(false);
  const [errorForm, setErrorForm] = useState('');
  const [aviso, setAviso] = useState('');

  useEffect(() => {
    let vigente = true;
    setCargando(true);
    setError('');
    listUsers()
      .then(r => { if (vigente) setUsuarios(r); })
      .catch(e => { if (vigente) setError(e.message); })
      .finally(() => { if (vigente) setCargando(false); });
    return () => { vigente = false; };
  }, [recarga]);

  async function enviar(e) {
    e.preventDefault();
    setErrorForm('');
    setAviso('');
    setGuardando(true);
    try {
      await createUser(form);
      setForm(FORM_VACIO);
      setAviso(`Usuario ${form.username} creado.`);
      setRecarga(r => r + 1);
    } catch (err) {
      setErrorForm(err.message);
    } finally {
      setGuardando(false);
    }
  }

  async function alternarActivo(usuario) {
    setError('');
    try {
      await setUserActive(usuario.id, !usuario.active);
      setRecarga(r => r + 1);
    } catch (err) {
      // El caso esperado es intentar desactivarse a uno mismo: el backend lo
      // rechaza con un mensaje que ya se entiende tal cual.
      setError(err.message);
    }
  }

  const editar = (campoNombre) => (e) => setForm(f => ({ ...f, [campoNombre]: e.target.value }));

  return (
    <div style={{ padding: '22px 26px' }}>
      <h1 style={{ fontSize: 18, fontWeight: 700, color: C.text, margin: '0 0 4px' }}>Usuarios</h1>
      <div style={{ fontSize: 12.5, color: C.textMuted, marginBottom: 20 }}>
        Altas y bajas de las cuentas del panel y de RunQA.
      </div>

      <form onSubmit={enviar} style={{ background: C.card, border: `1px solid ${C.border}`, borderRadius: 8, padding: 18, marginBottom: 22 }}>
        <div style={{ fontSize: 13, fontWeight: 600, color: C.text, marginBottom: 14 }}>Crear usuario</div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(190px, 1fr))', gap: 14 }}>
          <div>
            <label style={lbl} htmlFor="u-username">Usuario</label>
            <input id="u-username" style={campo} value={form.username} onChange={editar('username')} required minLength={3} maxLength={50} autoComplete="off" />
          </div>
          <div>
            <label style={lbl} htmlFor="u-fullname">Nombre completo</label>
            <input id="u-fullname" style={campo} value={form.fullName} onChange={editar('fullName')} required maxLength={100} autoComplete="off" />
          </div>
          <div>
            <label style={lbl} htmlFor="u-email">Correo</label>
            <input id="u-email" type="email" style={campo} value={form.email} onChange={editar('email')} required autoComplete="off" />
          </div>
          <div>
            <label style={lbl} htmlFor="u-password">Contraseña</label>
            <input id="u-password" type="password" style={campo} value={form.password} onChange={editar('password')} required minLength={8} autoComplete="new-password" />
          </div>
          <div>
            <label style={lbl} htmlFor="u-role">Rol</label>
            <select id="u-role" style={campo} value={form.role} onChange={editar('role')}>
              {ROLES.map(r => <option key={r} value={r}>{etiquetaDeRol(r)}</option>)}
            </select>
          </div>
        </div>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 16 }}>
          <button type="submit" disabled={guardando} style={{ ...btnPrimary, opacity: guardando ? .6 : 1 }}>
            {guardando ? 'Creando…' : 'Crear usuario'}
          </button>
          {errorForm && <span role="alert" style={{ fontSize: 12.5, color: '#B3261E' }}>{errorForm}</span>}
          {aviso && <span style={{ fontSize: 12.5, color: C.done }}>{aviso}</span>}
        </div>
      </form>

      {cargando && <div style={{ padding: '32px 0', textAlign: 'center', color: C.textMuted, fontSize: 13 }}>Cargando usuarios…</div>}

      {error && (
        <div style={{ padding: '14px 0' }}>
          <div role="alert" style={{ fontSize: 13, color: '#B3261E' }}>{error}</div>
          <button onClick={() => setRecarga(r => r + 1)} style={{ ...btnGhost, marginTop: 10 }}>Reintentar</button>
        </div>
      )}

      {!cargando && usuarios && (
        <div style={{ background: C.card, border: `1px solid ${C.border}`, borderRadius: 8, overflow: 'hidden' }}>
          <div style={{ display: 'grid', gridTemplateColumns: celdas, gap: 12, padding: '11px 16px', background: '#F8FAFC', borderBottom: `1px solid ${C.border}`, fontSize: 11, fontWeight: 700, color: C.textMuted, textTransform: 'uppercase', letterSpacing: .5 }}>
            <div>Usuario</div><div>Nombre</div><div>Correo</div><div>Rol</div><div>Alta</div><div>Estado</div>
          </div>
          {usuarios.map(u => (
            <div key={u.id} style={{ display: 'grid', gridTemplateColumns: celdas, gap: 12, padding: '12px 16px', borderBottom: `1px solid ${C.border}`, fontSize: 12.5, alignItems: 'center', color: u.active ? C.text : C.textFaint }}>
              <div style={{ fontWeight: 600 }}>{u.username}</div>
              <div>{u.fullName}</div>
              <div style={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{u.email}</div>
              <div>{etiquetaDeRol(u.role)}</div>
              <div>{formatearFecha(u.createdAt)}</div>
              <div>
                <button
                  onClick={() => alternarActivo(u)}
                  title={u.active ? 'Desactivar' : 'Reactivar'}
                  style={{ ...btnGhost, padding: '5px 10px', fontSize: 11.5, color: u.active ? C.repair : C.done }}
                >
                  {u.active ? 'Desactivar' : 'Reactivar'}
                </button>
              </div>
            </div>
          ))}
          {usuarios.length === 0 && (
            <div style={{ padding: '28px 16px', textAlign: 'center', color: C.textMuted, fontSize: 12.5 }}>
              No hay usuarios cargados.
            </div>
          )}
        </div>
      )}
    </div>
  );
}
```

- [ ] **Step 3: Agregar la pestaña al Sidebar, solo para INFRA**

En `src/components/Sidebar.jsx`, reemplazar las líneas 9-16 (el cuerpo hasta `navItems` inclusive):

```jsx
  const { tab, setTab, logout, session } = useApp();
  // Resultados y Métricas tienen datos reales. Las demás pestañas se habilitan
  // en las rebanadas siguientes: un panel que mezcla datos reales con el seed
  // es peor que uno chico.
  const navItems = [
    { id: 'results', label: 'Resultados', icon: ICONS.check },
    { id: 'metrics', label: 'Métricas', icon: ICONS.chart },
    // Ocultar la pestaña no es la autorización: el backend restringe
    // /api/users/** a INFRA. Acá solo se evita mostrar lo que no serviría.
    ...(puedeGestionarUsuarios(session?.role)
      ? [{ id: 'users', label: 'Usuarios', icon: ICONS.users }]
      : []),
  ];
```

Agregar el import junto al de `etiquetaDeRol` (que ya está desde la tarea 6):

```js
import { etiquetaDeRol, puedeGestionarUsuarios } from '../auth/access.js';
```

`ICONS.users` ya existe en `src/components/Icon.jsx` (línea 5); no hay que agregar ningún ícono.

- [ ] **Step 4: Rutear la pestaña en `MainApp`**

En `src/screens/MainApp.jsx`, agregar el import debajo de la línea 6:

```js
import UsersTab from './UsersTab.jsx';
```

y agregar la línea después de la 17:

```jsx
          {tab === 'users' && <UsersTab />}
```

- [ ] **Step 5: Verificar que los tests y el build siguen en pie**

Run: `npm test && npm run build`
Expected: PASS los 6 tests de la tarea 6, y build exitoso.

- [ ] **Step 6: Verificación manual contra el backend**

Levantar el backend (`mvn spring-boot:run` con PostgreSQL y las variables de entorno) y el frontend (`npm run dev`), y comprobar:

1. Entrar con `admin` (rol INFRA): el sidebar muestra "Usuarios" y abajo dice "Infraestructura".
2. La pestaña Usuarios lista al menos a `admin`. Ninguna respuesta trae `password` (verificar en la pestaña Red del navegador).
3. Crear un usuario con rol `QA_ANALYST` y **cerrar sesión e iniciar sesión con él**: debe rechazarlo el login con el mensaje del panel, no con un 403. Que llegue a autenticarse es lo que prueba que el bug de `active` está arreglado.
4. Volver como `admin` y desactivar a ese usuario: la fila queda en gris y el botón dice "Reactivar".
5. Intentar desactivar a `admin` estando logueado como `admin`: aparece "No podés desactivar tu propio usuario".

- [ ] **Step 7: Commit**

```bash
git add src/api/users.js src/screens/UsersTab.jsx src/screens/MainApp.jsx src/components/Sidebar.jsx
git commit -m "feat(usuarios): pantalla de gestión de usuarios para infraestructura"
```

---

## Orden de despliegue

**Frontend primero, después backend, y la migración inmediatamente después del backend.**

1. **Desplegar el frontend (tareas 6–7).**
2. **Desplegar el backend (tareas 1–5).**
3. **Correr `migrations/2026-08-03-rol-infra.sql` contra la base de Render**, apenas el backend nuevo esté arriba.
4. Verificar con las consultas del pie del script.

### Por qué en ese orden

**El frontend va primero porque el viejo no tolera un `admin` que sea INFRA.** El
frontend anterior corta el login con `sesion.role !== 'QA_LEAD'`: apenas la
migración pone `admin.role = 'INFRA'`, ese `admin` queda afuera del panel hasta
que aterrice el despliegue del frontend. Desplegándolo primero, esa ventana no
existe.

**Adelantar el frontend no rompe nada contra el backend viejo**, que es lo que
lo vuelve seguro: es un no-op estricto mientras `admin` siga siendo `QA_LEAD`.
`puedeEntrarAlPanel` acepta `QA_LEAD`, `etiquetaDeRol('QA_LEAD')` sigue
resolviendo, y `puedeGestionarUsuarios('QA_LEAD')` da `false`, así que la
pestaña Usuarios no se dibuja y `/api/users` —que en el backend viejo no
existe— no se llama nunca.

**La migración va después del backend, y el hueco entre los dos hay que
mantenerlo corto.** Corrida antes, queda una ventana en la que la base ya dice
`INFRA` pero el backend viejo sigue en línea: el login de `admin` revienta en
`UserRole.valueOf("INFRA")`, porque ese enum todavía no conoce el valor.
Corriéndola inmediatamente después de que el backend nuevo esté arriba, esa
ventana se reduce a nada.

El costo de invertir el orden respecto de la versión anterior de este plan es
acotado y conocido: entre el paso 2 y el 3 el backend nuevo ya está en línea
pero el CHECK constraint sigue siendo el viejo, así que crear un usuario `INFRA`
desde el panel falla hasta que corra la migración. Es una operación que nadie
hace en el minuto siguiente al despliegue; que `admin` no pueda entrar al panel,
en cambio, duele desde el primer segundo.

El paso 3 no es opcional y no se ejecuta solo: no hay Flyway ni Liquibase en el
proyecto.
