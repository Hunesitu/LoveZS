package com.lovezs.service;

import com.lovezs.common.ApiException;
import com.lovezs.common.Args;
import com.lovezs.config.AppProperties;
import com.lovezs.dto.Views;
import com.lovezs.entity.UserEntity;
import com.lovezs.repository.UserRepository;
import com.lovezs.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties properties;
    private final Views views;

    /** POST /api/auth/register/ -> {user, token:{access,refresh}} with HTTP 201. */
    @Transactional
    public Map<String, Object> register(Map<String, Object> body) {
        if (!properties.getCompat().isRegistrationEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "当前已关闭公开注册，请联系管理员");
        }
        String username = Args.str(body, "username");
        String password = Args.str(body, "password");
        if (username == null || username.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "注册失败：用户名不能为空");
        }
        if (password == null || password.length() < 6) {
            // UserRegisterSerializer.validate_password: minimum 6 characters.
            throw new ApiException(HttpStatus.BAD_REQUEST, "注册失败：密码至少需要6个字符");
        }
        if (userRepository.existsByUsername(username)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "注册失败：用户名已存在");
        }

        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(password));
        user.setFirstName("");
        user.setLastName("");
        user.setEmail("");
        user.setIsStaff(false);
        user.setIsSuperuser(false);
        user.setIsActive(true);
        user.setDateJoined(Instant.now());
        userRepository.save(user);

        return authPayload(user, jwtService.createRefreshToken(user.getId()));
    }

    /**
     * POST /api/auth/login/ -> {user, token:{access,refresh}} with HTTP 200.
     *
     * <p>Compatibility note: the Vue client (client.ts) refreshes tokens by POSTing
     * {refresh} to this same URL. Django's TokenObtainPairView rejects that, so token
     * refresh is currently broken in production. We honour it here when enabled, which
     * keeps every existing client working AND fixes the bug.
     */
    public Map<String, Object> login(Map<String, Object> body) {
        String refresh = Args.str(body, "refresh");
        String username = Args.str(body, "username");
        if (refresh != null && (username == null || username.isBlank())
                && properties.getCompat().isRefreshOnLogin()) {
            JwtService.Payload payload = jwtService.verify(refresh, JwtService.TYPE_REFRESH);
            UserEntity user = userRepository.findById((int) payload.userId())
                    .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "用户不存在"));
            return authPayload(user, refresh, jwtService.createAccessToken(user.getId()));
        }

        String password = Args.str(body, "password");
        UserEntity user = username == null ? null : userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "该用户不存在，请先注册");
        }
        if (password == null || !passwordEncoder.matches(password, user.getPassword())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "密码错误");
        }
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "账号已被禁用");
        }
        return authPayload(user, jwtService.createRefreshToken(user.getId()));
    }

    private Map<String, Object> authPayload(UserEntity user, String refresh) {
        return authPayload(user, refresh, jwtService.createAccessToken(user.getId()));
    }

    private Map<String, Object> authPayload(UserEntity user, String refresh, String access) {
        Map<String, Object> token = new LinkedHashMap<>();
        token.put("access", access);
        token.put("refresh", refresh);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("user", views.user(user));
        data.put("token", token);
        return data;
    }

    /**
     * POST /api/auth/logout/.
     * Django calls RefreshToken.blacklist() but the token_blacklist app is NOT installed,
     * so today it returns HTTP 400 "登出失败". With stateless JWT there is nothing to
     * revoke server-side; we return success and let the client discard its tokens.
     */
    public void logout(Map<String, Object> body) {
        // Intentionally a no-op. See MIGRATION.md.
    }

    public Map<String, Object> profile(Integer userId) {
        return Map.of("user", views.user(require(userId)));
    }

    @Transactional
    public Map<String, Object> updateProfile(Integer userId, Map<String, Object> body) {
        UserEntity user = require(userId);
        String username = Args.str(body, "username");
        if (username != null && !username.isBlank() && !username.equals(user.getUsername())) {
            if (userRepository.existsByUsername(username)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "更新失败：用户名已存在");
            }
            user.setUsername(username);
        }
        if (body.containsKey("email") && body.get("email") != null) {
            user.setEmail(String.valueOf(body.get("email")));
        }
        if (body.containsKey("first_name") && body.get("first_name") != null) {
            user.setFirstName(String.valueOf(body.get("first_name")));
        }
        if (body.containsKey("last_name") && body.get("last_name") != null) {
            user.setLastName(String.valueOf(body.get("last_name")));
        }
        userRepository.save(user);
        return Map.of("user", views.user(user));
    }

    @Transactional
    public void changePassword(Integer userId, Map<String, Object> body) {
        UserEntity user = require(userId);
        String oldPassword = Args.str(body, "old_password");
        String newPassword = Args.str(body, "new_password");
        if (oldPassword == null || newPassword == null) {
            throw ApiException.badRequest("请提供旧密码和新密码");
        }
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw ApiException.badRequest("旧密码错误");
        }
        if (newPassword.length() < 6 || newPassword.matches("\\d+")
                || newPassword.toLowerCase().contains(user.getUsername().toLowerCase())) {
            // Approximates Django's MinimumLength / NumericPassword / UserAttributeSimilarity validators.
            throw ApiException.badRequest("新密码不符合安全要求");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    private UserEntity require(Integer userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "用户不存在"));
    }
}
