package com.lovezs.controller;

import com.lovezs.common.ApiResponse;
import com.lovezs.security.AuthUser;
import com.lovezs.service.PhotoService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/photos")
@RequiredArgsConstructor
public class PhotoController {

    private final PhotoService photoService;

    @GetMapping("/")
    public Map<String, Object> list(@RequestParam Map<String, String> query,
                                    HttpServletRequest request) {
        return photoService.list(query, request);
    }

    /** DRF CreateModelMixin: raw serializer body + HTTP 201 (no success envelope). */
    @PostMapping("/")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(photoService.create(body, AuthUser.require()));
    }

    @GetMapping("/{id}/")
    public Map<String, Object> retrieve(@PathVariable Long id) {
        return ApiResponse.success(photoService.retrieve(id));
    }

    @PutMapping("/{id}/")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return photoService.update(id, body, false, AuthUser.require());
    }

    @PatchMapping("/{id}/")
    public Map<String, Object> partialUpdate(@PathVariable Long id,
                                             @RequestBody Map<String, Object> body) {
        return photoService.update(id, body, true, AuthUser.require());
    }

    @DeleteMapping("/{id}/")
    public Map<String, Object> destroy(@PathVariable Long id) {
        photoService.delete(id, AuthUser.current().orElse(null));
        return ApiResponse.success("照片删除成功");
    }

    @PostMapping("/upload/")
    public Map<String, Object> upload(
            @RequestParam(value = "photos", required = false) MultipartFile[] photos) {
        PhotoService.UploadResult result = photoService.upload(photos, AuthUser.current().orElse(null));
        return ApiResponse.success(result.data(), result.message());
    }
}
