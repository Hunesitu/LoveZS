package com.lovezs.controller;

import com.lovezs.common.ApiResponse;
import com.lovezs.security.AuthUser;
import com.lovezs.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register/")
    public ResponseEntity<Map<String, Object>> register(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(authService.register(body), "注册成功"));
    }

    @PostMapping("/login/")
    public Map<String, Object> login(@RequestBody Map<String, Object> body) {
        return ApiResponse.success(authService.login(body), "登录成功");
    }

    @PostMapping("/logout/")
    public Map<String, Object> logout(@RequestBody(required = false) Map<String, Object> body) {
        authService.logout(body);
        return ApiResponse.success("登出成功");
    }

    @GetMapping("/profile/")
    public Map<String, Object> profile() {
        return ApiResponse.success(authService.profile(AuthUser.require().getId()));
    }

    @PutMapping("/profile/")
    public Map<String, Object> updateProfile(@RequestBody Map<String, Object> body) {
        return ApiResponse.success(authService.updateProfile(AuthUser.require().getId(), body),
                "个人信息更新成功");
    }

    @PostMapping("/change-password/")
    public Map<String, Object> changePassword(@RequestBody Map<String, Object> body) {
        authService.changePassword(AuthUser.require().getId(), body);
        return ApiResponse.success("密码修改成功");
    }
}
