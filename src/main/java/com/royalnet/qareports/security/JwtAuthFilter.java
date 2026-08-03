package com.royalnet.qareports.security;

import com.royalnet.qareports.entity.User;
import com.royalnet.qareports.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final UserDetailsService userDetailsService;
    private final UserDetailsChecker accountStatusChecker = new AccountStatusUserDetailsChecker();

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

    private String parseJwt(HttpServletRequest req) {
        String header = req.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }
}

// ─── UserDetailsService ──────────────────────────────────────────────────────

@Service
@RequiredArgsConstructor
class QaUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + username));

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
    }
}
