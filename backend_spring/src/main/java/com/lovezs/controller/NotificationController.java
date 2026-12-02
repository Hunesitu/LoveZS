package com.lovezs.controller;

import com.lovezs.common.ApiResponse;
import com.lovezs.security.AuthUser;
import com.lovezs.service.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping("/")
    public Map<String, Object> list(@RequestParam Map<String, String> query,
                                    HttpServletRequest request) {
        return notificationService.list(query, AuthUser.require().getId(), request);
    }

    /** DRF CreateModelMixin returns raw serializer data with 201. */
    @PostMapping("/")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(notificationService.create(body, AuthUser.require().getId()));
    }

    /** DRF RetrieveModelMixin: bare serializer dict, no success envelope. */
    @GetMapping("/{id}/")
    public Map<String, Object> retrieve(@PathVariable Long id) {
        return notificationService.retrieveRaw(id, AuthUser.require().getId());
    }

    /** DRF UpdateModelMixin (full replace) returns the bare serializer dict. */
    @PutMapping("/{id}/")
    public Map<String, Object> update(@PathVariable Long id,
                                      @RequestBody Map<String, Object> body) {
        return notificationService.replace(id, body, AuthUser.require().getId());
    }

    /** Django overrides partial_update to "mark as read" with a success envelope. */
    @PatchMapping("/{id}/")
    public Map<String, Object> partialUpdate(@PathVariable Long id) {
        return ApiResponse.success(notificationService.markRead(id, AuthUser.require().getId()),
                "标记已读成功");
    }

    /** DRF DestroyModelMixin returns 204 with no body. */
    @DeleteMapping("/{id}/")
    public ResponseEntity<Void> destroy(@PathVariable Long id) {
        notificationService.delete(id, AuthUser.require().getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all/")
    public Map<String, Object> readAll() {
        Map<String, Object> data = notificationService.markAllRead(AuthUser.require().getId());
        return ApiResponse.success(data, "已更新 " + data.get("updated_count") + " 条消息为已读");
    }
}
