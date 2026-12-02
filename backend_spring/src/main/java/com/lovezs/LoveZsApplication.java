package com.lovezs;

import com.lovezs.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * LoveZs Spring Boot backend.
 *
 * <p>Replaces the Django/Gunicorn process behind the existing nginx reverse proxy while
 * keeping the exact same /api/ contract and reusing the Django-created PostgreSQL schema.
 *
 * <p>UserDetailsServiceAutoConfiguration is excluded because authentication is entirely
 * stateless (JwtAuthenticationFilter + DjangoPasswordEncoder). Leaving it enabled makes
 * Spring Boot generate a random in-memory admin password on every boot and log it, which
 * is misleading in production even though formLogin/httpBasic are disabled.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableConfigurationProperties(AppProperties.class)
public class LoveZsApplication {

    public static void main(String[] args) {
        SpringApplication.run(LoveZsApplication.class, args);
    }
}
