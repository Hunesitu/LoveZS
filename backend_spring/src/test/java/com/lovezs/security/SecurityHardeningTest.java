package com.lovezs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lovezs.common.ApiException;
import com.lovezs.common.ApiResponse;
import com.lovezs.common.GlobalExceptionHandler;
import com.lovezs.config.AppProperties;
import com.lovezs.config.SecurityConfig;
import com.lovezs.controller.AuthController;
import com.lovezs.controller.MiscController;
import com.lovezs.dto.Views;
import com.lovezs.entity.UserEntity;
import com.lovezs.repository.UserRepository;
import com.lovezs.service.AuthService;
import com.lovezs.service.BackupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.boot.web.servlet.context.AnnotationConfigServletWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityHardeningTest {

    private static final String TEST_JWT_SECRET = "security-hardening-test-secret-key";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static AppProperties newProperties() {
        AppProperties properties = new AppProperties();
        properties.getJwt().setSecret(TEST_JWT_SECRET);
        properties.getPassword().setPbkdf2Iterations(1000);
        return properties;
    }

    private static void authenticate(AuthUser user) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    void appPropertiesCompatDefaultsAreSecure() {
        AppProperties properties = new AppProperties();
        assertFalse(properties.getCompat().isRegistrationEnabled());
        assertFalse(properties.getCompat().isPublicReadEnabled());
        assertTrue(properties.getCompat().isBackupExportRequiresAuth());
        assertTrue(properties.getCompat().isRefreshOnLogin());
    }

    @Test
    void registerThrowsForbiddenWhenRegistrationDisabled() {
        AppProperties properties = newProperties();
        UserRepository userRepository = mock(UserRepository.class);
        Views views = mock(Views.class);
        AuthService authService = new AuthService(
                userRepository,
                new DjangoPasswordEncoder(properties),
                new JwtService(properties),
                properties,
                views);

        ApiException ex = assertThrows(ApiException.class,
                () -> authService.register(Map.of("username", "alice", "password", "secret123")));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("当前已关闭公开注册，请联系管理员", ex.getMessage());
        verifyNoInteractions(userRepository);
    }

    @Test
    void registerSucceedsWhenRegistrationEnabled() {
        AppProperties properties = newProperties();
        properties.getCompat().setRegistrationEnabled(true);

        UserRepository userRepository = mock(UserRepository.class);
        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> {
            UserEntity user = inv.getArgument(0);
            user.setId(42);
            return user;
        });

        Views views = mock(Views.class);
        when(views.user(any(UserEntity.class))).thenAnswer(inv -> {
            UserEntity u = inv.getArgument(0);
            return Map.of("id", u.getId(), "username", u.getUsername());
        });

        JwtService jwtService = new JwtService(properties);
        AuthService authService = new AuthService(
                userRepository,
                new DjangoPasswordEncoder(properties),
                jwtService,
                properties,
                views);

        Map<String, Object> result = authService.register(
                Map.of("username", "alice", "password", "secret123"));

        @SuppressWarnings("unchecked")
        Map<String, Object> userMap = (Map<String, Object>) result.get("user");
        @SuppressWarnings("unchecked")
        Map<String, Object> tokenMap = (Map<String, Object>) result.get("token");

        assertEquals(42, userMap.get("id"));
        assertEquals("alice", userMap.get("username"));
        assertEquals(42L, jwtService.verify(String.valueOf(tokenMap.get("access")), JwtService.TYPE_ACCESS).userId());
        assertEquals(42L, jwtService.verify(String.valueOf(tokenMap.get("refresh")), JwtService.TYPE_REFRESH).userId());
        verify(userRepository).save(any(UserEntity.class));
    }

    @Test
    void exportBackupRejectsUnauthenticatedWhenAuthRequired() {
        BackupService backupService = mock(BackupService.class);
        AppProperties properties = newProperties();
        MiscController controller = new MiscController(backupService, properties);

        ApiException ex = assertThrows(ApiException.class, controller::exportBackup);
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatus());
        assertEquals("请先登录", ex.getMessage());
        verifyNoInteractions(backupService);
    }

    @Test
    void exportBackupRejectsNonStaffWhenAuthRequired() {
        BackupService backupService = mock(BackupService.class);
        AppProperties properties = newProperties();
        MiscController controller = new MiscController(backupService, properties);
        authenticate(new AuthUser(2, "member", "", false, true, false));

        ApiException ex = assertThrows(ApiException.class, controller::exportBackup);
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("仅管理员可导出备份", ex.getMessage());
        verifyNoInteractions(backupService);
    }

    @Test
    void exportBackupAllowsStaffWhenAuthRequired() throws Exception {
        BackupService backupService = mock(BackupService.class);
        when(backupService.filename()).thenReturn("lovezs-media-backup-2026-12-25.zip");

        AppProperties properties = newProperties();
        MiscController controller = new MiscController(backupService, properties);
        authenticate(new AuthUser(1, "admin", "", true, true, true));

        ResponseEntity<StreamingResponseBody> response = controller.exportBackup();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(MediaType.APPLICATION_OCTET_STREAM, response.getHeaders().getContentType());
        assertEquals("attachment; filename=\"lovezs-media-backup-2026-12-25.zip\"",
                response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        assertNotNull(response.getBody());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        response.getBody().writeTo(out);
        verify(backupService).writeZip(out);
    }

    @Test
    void exportBackupAllowsAnonymousWhenAuthDisabled() {
        BackupService backupService = mock(BackupService.class);
        when(backupService.filename()).thenReturn("lovezs-media-backup.zip");

        AppProperties properties = newProperties();
        properties.getCompat().setBackupExportRequiresAuth(false);
        MiscController controller = new MiscController(backupService, properties);

        ResponseEntity<StreamingResponseBody> response = controller.exportBackup();
        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    @Test
    void securityFilterChainRequiresAuthForReadsByDefault() throws Exception {
        AppProperties properties = newProperties();
        try (TestSecurityContext env = TestSecurityContext.start(properties)) {
            MockMvc mvc = env.mockMvc;

            mvc.perform(get("/api/diaries/"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("请先登录"));

            mvc.perform(head("/api/diaries/"))
                    .andExpect(status().isUnauthorized());

            mvc.perform(get("/api/photos/"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("请先登录"));

            mvc.perform(get("/api/countdowns/"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("请先登录"));

            mvc.perform(get("/api/backup/export/"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("请先登录"));

            mvc.perform(get("/api/health/"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("ok"));

            mvc.perform(post("/api/auth/register/")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"alice\",\"password\":\"secret123\"}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("当前已关闭公开注册，请联系管理员"));

            String memberToken = env.jwtService.createAccessToken(2);
            mvc.perform(get("/api/diaries/").header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
                    .andExpect(status().isOk());

            mvc.perform(get("/api/backup/export/").header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("仅管理员可导出备份"));

            String staffToken = env.jwtService.createAccessToken(1);
            mvc.perform(get("/api/backup/export/").header(HttpHeaders.AUTHORIZATION, "Bearer " + staffToken))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void securityFilterChainPermitsAnonymousReadsWhenPublicReadEnabled() throws Exception {
        AppProperties properties = newProperties();
        properties.getCompat().setPublicReadEnabled(true);
        try (TestSecurityContext env = TestSecurityContext.start(properties)) {
            MockMvc mvc = env.mockMvc;

            mvc.perform(get("/api/diaries/")).andExpect(status().isOk());
            mvc.perform(head("/api/diaries/")).andExpect(status().isOk());
            mvc.perform(get("/api/photos/")).andExpect(status().isOk());
            mvc.perform(get("/api/countdowns/")).andExpect(status().isOk());

            mvc.perform(post("/api/diaries/")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.message").value("请先登录"));

            mvc.perform(get("/api/backup/export/"))
                    .andExpect(status().isUnauthorized());
        }
    }

    private static final class TestSecurityContext implements AutoCloseable {
        final AnnotationConfigServletWebApplicationContext context;
        final MockMvc mockMvc;
        final JwtService jwtService;

        private TestSecurityContext(AnnotationConfigServletWebApplicationContext context,
                                    MockMvc mockMvc, JwtService jwtService) {
            this.context = context;
            this.mockMvc = mockMvc;
            this.jwtService = jwtService;
        }

        static TestSecurityContext start(AppProperties properties) {
            UserRepository userRepository = mock(UserRepository.class);
            UserEntity staff = new UserEntity();
            staff.setId(1);
            staff.setUsername("admin");
            staff.setEmail("");
            staff.setIsStaff(true);
            staff.setIsActive(true);
            staff.setIsSuperuser(true);

            UserEntity member = new UserEntity();
            member.setId(2);
            member.setUsername("member");
            member.setEmail("");
            member.setIsStaff(false);
            member.setIsActive(true);
            member.setIsSuperuser(false);

            when(userRepository.findById(1)).thenReturn(Optional.of(staff));
            when(userRepository.findById(2)).thenReturn(Optional.of(member));

            BackupService backupService = mock(BackupService.class);
            when(backupService.filename()).thenReturn("lovezs-media-backup.zip");

            Views views = mock(Views.class);
            JwtService jwtService = new JwtService(properties);

            AnnotationConfigServletWebApplicationContext ctx =
                    new AnnotationConfigServletWebApplicationContext();
            ctx.setServletContext(new MockServletContext());
            ctx.registerBean(AppProperties.class, () -> properties);
            ctx.registerBean(ObjectMapper.class, () -> new ObjectMapper());
            ctx.registerBean(UserRepository.class, () -> userRepository);
            ctx.registerBean(BackupService.class, () -> backupService);
            ctx.registerBean(Views.class, () -> views);
            ctx.registerBean(JwtService.class, () -> jwtService);
            ctx.register(TestWebConfig.class);
            ctx.refresh();

            MockMvc mvc = MockMvcBuilders.webAppContextSetup(ctx)
                    .apply(springSecurity())
                    .build();
            return new TestSecurityContext(ctx, mvc, jwtService);
        }

        @Override
        public void close() {
            context.close();
        }
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, GlobalExceptionHandler.class})
    static class TestWebConfig {

        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
            return new JwtAuthenticationFilter(jwtService, userRepository);
        }

        @Bean
        AuthService authService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                                JwtService jwtService, AppProperties properties, Views views) {
            return new AuthService(userRepository, passwordEncoder, jwtService, properties, views);
        }

        @Bean
        AuthController authController(AuthService authService) {
            return new AuthController(authService);
        }

        @Bean
        MiscController miscController(BackupService backupService, AppProperties properties) {
            return new MiscController(backupService, properties);
        }

        @Bean
        StubReadController stubReadController() {
            return new StubReadController();
        }
    }

    @RestController
    static class StubReadController {

        @GetMapping("/api/diaries/")
        Map<String, Object> listDiaries() {
            return ApiResponse.success(List.of());
        }

        @PostMapping("/api/diaries/")
        Map<String, Object> createDiary() {
            return ApiResponse.success(Map.of());
        }

        @GetMapping("/api/photos/")
        Map<String, Object> listPhotos() {
            return ApiResponse.success(List.of());
        }

        @GetMapping("/api/countdowns/")
        Map<String, Object> listCountdowns() {
            return ApiResponse.success(List.of());
        }
    }
}
