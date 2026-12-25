package com.lovezs.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lovezs.common.ApiResponse;
import com.lovezs.security.DjangoPasswordEncoder;
import com.lovezs.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Mirrors the effective DRF permission matrix:
 * - optional anonymous GET/HEAD on diaries / photos / countdowns when compat.publicReadEnabled=true
 *   (authenticated by default)
 * - authenticated writes (object-level owner / staff checks live in the services)
 * - authenticated-only notifications, games, profile, backup/export, admin/clear
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        var authz = http.authorizeHttpRequests(registry -> {
            registry.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
            registry.requestMatchers("/api/health/", "/api/auth/register/", "/api/auth/login/").permitAll();
            if (properties.getCompat().isPublicReadEnabled()) {
                registry.requestMatchers(HttpMethod.GET,
                        "/api/diaries/**", "/api/photos/**", "/api/countdowns/**").permitAll();
                registry.requestMatchers(HttpMethod.HEAD,
                        "/api/diaries/**", "/api/photos/**", "/api/countdowns/**").permitAll();
            }
            registry.requestMatchers("/media/**", "/static/**", "/error", "/").permitAll();
            if (!properties.getCompat().isBackupExportRequiresAuth()) {
                // Escape hatch to reproduce the (unsafe) Django behaviour exactly.
                registry.requestMatchers(HttpMethod.GET, "/api/backup/export/").permitAll();
            }
            registry.anyRequest().authenticated();
        });

        authz.csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> writeError(res, 401, "请先登录"))
                        .accessDeniedHandler((req, res, e) -> writeError(res, 403, "没有权限执行此操作")))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new DjangoPasswordEncoder(properties);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = properties.getCors().getAllowedOrigins();
        config.setAllowedOrigins(origins == null || origins.isEmpty()
                ? List.of("http://localhost:5173", "http://127.0.0.1:5173") : origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Content-Disposition"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private void writeError(jakarta.servlet.http.HttpServletResponse response, int status, String message)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(ApiResponse.error(message)));
    }
}
