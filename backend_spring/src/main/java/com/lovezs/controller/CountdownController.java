package com.lovezs.controller;

import com.lovezs.common.ApiResponse;
import com.lovezs.security.AuthUser;
import com.lovezs.service.CountdownService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/countdowns")
@RequiredArgsConstructor
public class CountdownController {

    private final CountdownService countdownService;

    @GetMapping("/")
    public Map<String, Object> list(@RequestParam Map<String, String> query,
                                    HttpServletRequest request) {
        return countdownService.list(query, request);
    }

    @PostMapping("/")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success(countdownService.create(body, AuthUser.current().orElse(null)),
                "重要日创建成功");
    }

    @GetMapping("/{id}/")
    public Map<String, Object> retrieve(@PathVariable Long id) {
        return ApiResponse.success(countdownService.retrieve(id));
    }

    @PutMapping("/{id}/")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return ApiResponse.success(
                countdownService.update(id, body, AuthUser.current().orElse(null), false),
                "重要日更新成功");
    }

    @PatchMapping("/{id}/")
    public Map<String, Object> partialUpdate(@PathVariable Long id,
                                             @RequestBody Map<String, Object> body) {
        return ApiResponse.success(
                countdownService.update(id, body, AuthUser.current().orElse(null), true),
                "重要日更新成功");
    }

    @DeleteMapping("/{id}/")
    public Map<String, Object> destroy(@PathVariable Long id) {
        countdownService.delete(id, AuthUser.current().orElse(null));
        return ApiResponse.success("重要日删除成功");
    }
}
