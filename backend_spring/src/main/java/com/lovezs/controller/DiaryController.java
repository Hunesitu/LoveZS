package com.lovezs.controller;

import com.lovezs.common.ApiResponse;
import com.lovezs.common.Args;
import com.lovezs.security.AuthUser;
import com.lovezs.service.DiaryService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/diaries")
@RequiredArgsConstructor
public class DiaryController {

    private final DiaryService diaryService;

    @GetMapping("/")
    public Map<String, Object> list(@RequestParam Map<String, String> query,
                                    HttpServletRequest request) {
        return diaryService.list(query, AuthUser.current().orElse(null), request);
    }

    @PostMapping("/")
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success(diaryService.create(body, AuthUser.current().orElse(null)),
                "日记创建成功");
    }

    @GetMapping("/{id}/")
    public Map<String, Object> retrieve(@PathVariable Long id) {
        return ApiResponse.success(diaryService.retrieve(id, AuthUser.current().orElse(null)));
    }

    @PutMapping("/{id}/")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return ApiResponse.success(diaryService.update(id, body, AuthUser.current().orElse(null), false),
                "日记更新成功");
    }

    @PatchMapping("/{id}/")
    public Map<String, Object> partialUpdate(@PathVariable Long id,
                                             @RequestBody Map<String, Object> body) {
        return ApiResponse.success(diaryService.update(id, body, AuthUser.current().orElse(null), true),
                "日记更新成功");
    }

    @DeleteMapping("/{id}/")
    public Map<String, Object> destroy(@PathVariable Long id) {
        diaryService.delete(id, AuthUser.current().orElse(null));
        return ApiResponse.success("日记删除成功");
    }

    @GetMapping("/meta/categories/")
    public Map<String, Object> categories() {
        return ApiResponse.success(diaryService.categories());
    }

    @GetMapping("/meta/tags/")
    public Map<String, Object> tags() {
        return ApiResponse.success(diaryService.tags());
    }

    @PostMapping("/{id}/photos/")
    public Map<String, Object> attachPhotos(@PathVariable Long id,
                                            @RequestBody Map<String, Object> body) {
        diaryService.attachPhotos(id, Args.longList(body, "photoIds", "photo_ids"),
                AuthUser.current().orElse(null));
        return ApiResponse.success("照片关联成功");
    }

    @DeleteMapping("/{id}/photos/{photoId}/")
    public Map<String, Object> removePhoto(@PathVariable Long id, @PathVariable Long photoId) {
        diaryService.removePhoto(id, photoId, AuthUser.current().orElse(null));
        return ApiResponse.success("照片移除成功");
    }

    @GetMapping("/{id}/comments/")
    public Map<String, Object> comments(@PathVariable Long id) {
        return ApiResponse.success(diaryService.comments(id, AuthUser.current().orElse(null)));
    }

    @PostMapping("/{id}/comments/")
    public Map<String, Object> addComment(@PathVariable Long id,
                                          @RequestBody Map<String, Object> body) {
        return ApiResponse.success(diaryService.addComment(id, body, AuthUser.require()),
                "评论发表成功");
    }

    @DeleteMapping("/{id}/comments/{commentId}/")
    public Map<String, Object> deleteComment(@PathVariable Long id, @PathVariable Long commentId) {
        diaryService.deleteComment(id, commentId, AuthUser.require());
        return ApiResponse.success("评论删除成功");
    }

    @PostMapping("/{id}/pin/")
    public Map<String, Object> pin(@PathVariable Long id) {
        return ApiResponse.success(diaryService.setPinned(id, true, AuthUser.current().orElse(null)),
                "日记置顶成功");
    }

    @PostMapping("/{id}/unpin/")
    public Map<String, Object> unpin(@PathVariable Long id) {
        return ApiResponse.success(diaryService.setPinned(id, false, AuthUser.current().orElse(null)),
                "日记取消置顶成功");
    }

    @PostMapping("/{id}/favorite/")
    public Map<String, Object> favorite(@PathVariable Long id) {
        return ApiResponse.success(diaryService.setFavorite(id, true, AuthUser.require()),
                "日记已收藏");
    }

    @DeleteMapping("/{id}/favorite/")
    public Map<String, Object> unfavorite(@PathVariable Long id) {
        return ApiResponse.success(diaryService.setFavorite(id, false, AuthUser.require()),
                "已取消收藏");
    }
}
