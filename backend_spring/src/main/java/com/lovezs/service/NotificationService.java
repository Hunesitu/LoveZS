package com.lovezs.service;

import com.lovezs.common.ApiException;
import com.lovezs.common.Args;
import com.lovezs.common.PageResponse;
import com.lovezs.common.QuerySupport;
import com.lovezs.config.AppProperties;
import com.lovezs.dto.Views;
import com.lovezs.entity.Notification;
import com.lovezs.repository.NotificationRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repository;
    private final AppProperties properties;
    private final Views views;

    public Map<String, Object> list(Map<String, String> query, Integer userId,
                                    HttpServletRequest request) {
        int page = QuerySupport.page(query);
        int size = QuerySupport.pageSize(query, properties);
        Page<Notification> result = repository.findAll(
                (root, q, cb) -> cb.equal(root.get("userId"), userId),
                PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        long unread = repository.countByUserIdAndIsReadFalse(userId);

        List<Map<String, Object>> items = result.getContent().stream()
                .map(views::notification).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("notifications", items);
        payload.put("unread_count", unread);
        return PageResponse.of(result.getTotalElements(), page, size, payload, request);
    }

    /**
     * GET /api/notifications/{id}/ — NotificationViewSet does NOT override
     * RetrieveModelMixin, so DRF returns the bare serializer dict (flat), not an envelope.
     */
    public Map<String, Object> retrieveRaw(Long id, Integer userId) {
        return views.notification(find(id, userId));
    }

    /**
     * PUT /api/notifications/{id}/ — only partial_update is overridden in Django,
     * so PUT is DRF's default full UpdateModelMixin: required fields are type/title,
     * and the response is the bare serializer dict.
     */
    @Transactional
    public Map<String, Object> replace(Long id, Map<String, Object> body, Integer userId) {
        Notification n = find(id, userId);
        String type = Args.str(body, "type");
        String title = Args.str(body, "title");
        if (type == null || type.isBlank()) {
            throw ApiException.badRequest("type 不能为空");
        }
        if (!List.of("diary_comment", "diary_created", "diary_like").contains(type)) {
            throw ApiException.badRequest("type 不是合法选项");
        }
        if (title == null || title.isBlank()) {
            throw ApiException.badRequest("title 不能为空");
        }
        if (title.length() > 100) {
            throw ApiException.badRequest("title 不能超过 100 个字符");
        }
        n.setType(type);
        n.setTitle(title);
        n.setContent(Args.strOr(body, "", "content"));
        n.setIsRead(Args.bool(body, false, "is_read"));
        n.setFromUserId(Args.integer(body, "from_user"));
        n.setDiaryId(Args.lng(body, "diary"));
        n.setCommentId(Args.lng(body, "comment"));
        repository.save(n);
        return views.notification(n);
    }

    @Transactional
    public Map<String, Object> markRead(Long id, Integer userId) {
        Notification n = find(id, userId);
        n.setIsRead(true);
        repository.save(n);
        return Map.of("notification", views.notification(n));
    }

    @Transactional
    public Map<String, Object> markAllRead(Integer userId) {
        int updated = repository.markAllRead(userId);
        return Map.of("updated_count", updated);
    }

    @Transactional
    public Map<String, Object> create(Map<String, Object> body, Integer userId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(Args.strOr(body, "diary_created", "type"));
        n.setTitle(Args.strOr(body, "", "title"));
        n.setContent(Args.strOr(body, "", "content"));
        n.setIsRead(Args.bool(body, false, "is_read"));
        n.setCreatedAt(Instant.now());
        n.setFromUserId(Args.integer(body, "from_user"));
        n.setDiaryId(Args.lng(body, "diary"));
        n.setCommentId(Args.lng(body, "comment"));
        repository.save(n);
        return Map.of("notification", views.notification(n));
    }

    @Transactional
    public void delete(Long id, Integer userId) {
        repository.delete(find(id, userId));
    }

    private Notification find(Long id, Integer userId) {
        return repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "消息不存在"));
    }
}
