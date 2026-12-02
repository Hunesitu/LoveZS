package com.lovezs.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.file.Paths;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AppProperties properties;

    /** In production nginx serves /media/**; this keeps local development self-contained. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = Paths.get(properties.getMedia().getRoot()).toAbsolutePath().toUri().toString();
        registry.addResourceHandler("/media/**").addResourceLocations(location);
    }

    /**
     * Django's CommonMiddleware APPEND_SLASH redirects GET /api/diaries -> /api/diaries/.
     * Controllers in this project are mapped on the trailing-slash form only (the exact
     * DRF router contract), so we reproduce the redirect for safe methods.
     */
    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> trailingSlashRedirectFilter() {
        OncePerRequestFilter filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                String method = request.getMethod();
                String path = request.getRequestURI();
                boolean safe = "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method);
                if (safe && path.startsWith("/api/") && !path.endsWith("/") && !path.contains(".")) {
                    String target = path + "/";
                    if (request.getQueryString() != null) {
                        target += "?" + request.getQueryString();
                    }
                    response.setStatus(HttpServletResponse.SC_MOVED_PERMANENTLY);
                    response.setHeader("Location", target);
                    return;
                }
                chain.doFilter(request, response);
            }
        };
        FilterRegistrationBean<OncePerRequestFilter> registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns("/*");
        registration.setOrder(-100);
        return registration;
    }
}
