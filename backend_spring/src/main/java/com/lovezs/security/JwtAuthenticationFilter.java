package com.lovezs.security;

import com.lovezs.entity.UserEntity;
import com.lovezs.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Replaces DRF's JWTAuthentication: Bearer header -> access token -> auth_user lookup. */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                JwtService.Payload payload = jwtService.verify(header.substring(7), JwtService.TYPE_ACCESS);
                // simplejwt user_id is numeric; auth_user.id is a 4-byte integer.
                userRepository.findById((int) payload.userId())
                        .filter(UserEntity::getIsActive)
                        .ifPresent(user -> install(user, request));
            } catch (JwtService.JwtException ex) {
                // DRF would 401 even on public endpoints here; we stay lenient so that
                // an expired token does not break anonymous browsing.
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }

    private void install(UserEntity user, HttpServletRequest request) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
        if (user.getIsStaff() || user.getIsSuperuser()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
        }
        AuthUser principal = new AuthUser(user.getId(), user.getUsername(), user.getEmail(),
                user.getIsStaff(), user.getIsActive(), user.getIsSuperuser());
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, authorities);
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
