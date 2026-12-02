package com.lovezs.service;

import com.lovezs.common.ApiException;
import com.lovezs.common.Args;
import com.lovezs.common.PageResponse;
import com.lovezs.common.QuerySupport;
import com.lovezs.config.AppProperties;
import com.lovezs.dto.Views;
import com.lovezs.entity.Countdown;
import com.lovezs.repository.CountdownRepository;
import com.lovezs.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.lovezs.common.Args.str;

@Service
@RequiredArgsConstructor
public class CountdownService {

    private final CountdownRepository repository;
    private final AppProperties properties;
    private final Views views;

    private static final Map<String, String> ORDERING = Map.of(
            "target_date", "targetDate");

    public Map<String, Object> list(Map<String, String> query, HttpServletRequest request) {
        Specification<Countdown> spec = spec(query);
        int page = QuerySupport.page(query);
        int size = QuerySupport.pageSize(query, properties);
        Sort sort = QuerySupport.ordering(query, ORDERING, Sort.by(Sort.Direction.ASC, "targetDate"));

        Page<Countdown> result = repository.findAll(spec, PageRequest.of(page - 1, size, sort));
        List<Map<String, Object>> items = result.getContent().stream()
                .map(c -> views.countdown(c, false)).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("countdowns", items);
        return PageResponse.of(result.getTotalElements(), page, size, payload, request);
    }

    public Map<String, Object> retrieve(Long id) {
        return Map.of("countdown", views.countdown(find(id), true));
    }

    /** IsAdminOrReadOnly: only is_staff users may write. */
    @Transactional
    public Map<String, Object> create(Map<String, Object> body, AuthUser user) {
        requireStaff(user);
        Countdown c = new Countdown();
        apply(c, body, true);
        Instant now = Instant.now();
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        c.setCreatedById(user.getId());
        repository.save(c);
        return Map.of("countdown", views.countdown(c, true));
    }

    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body, AuthUser user, boolean partial) {
        requireStaff(user);
        Countdown c = find(id);
        apply(c, body, !partial);
        c.setUpdatedAt(Instant.now());
        repository.save(c);
        return Map.of("countdown", views.countdown(c, true));
    }

    @Transactional
    public void delete(Long id, AuthUser user) {
        requireStaff(user);
        repository.delete(find(id));
    }

    private void apply(Countdown c, Map<String, Object> body, boolean isCreate) {
        if (isCreate || body.containsKey("title")) {
            String title = str(body, "title");
            if (title == null || title.isBlank()) {
                throw ApiException.badRequest("标题不能为空");
            }
            c.setTitle(title);
        }
        if (body.containsKey("description")) {
            c.setDescription(str(body, "description") == null ? "" : str(body, "description"));
        } else if (isCreate) {
            c.setDescription("");
        }
        if (isCreate || body.containsKey("target_date")) {
            String raw = str(body, "target_date");
            if (raw == null || raw.isBlank()) {
                throw ApiException.badRequest("目标日期不能为空");
            }
            try {
                c.setTargetDate(LocalDate.parse(raw));
            } catch (Exception ex) {
                throw ApiException.badRequest("目标日期格式应为 YYYY-MM-DD");
            }
        }
        if (body.containsKey("type") && str(body, "type") != null) {
            c.setType(str(body, "type"));
        }
        String direction = str(body, "direction");
        if (direction != null && !direction.isBlank()) {
            c.setDirection(direction);
        } else if (isCreate) {
            // views.py create(): target date in the past -> countup, otherwise countdown.
            c.setDirection(c.getTargetDate().isBefore(LocalDate.now(ZoneOffset.UTC))
                    ? "countup" : "countdown");
        }
        if (body.containsKey("is_recurring")) {
            c.setIsRecurring(Args.bool(body, false, "is_recurring"));
        }
        // Django's validate_recurring_type converts null to '' because the DB column is NOT NULL.
        if (body.containsKey("recurring_type")) {
            String value = str(body, "recurring_type");
            c.setRecurringType(value == null ? "" : value);
        }
        if (body.containsKey("recurring_month")) {
            c.setRecurringMonth(Args.integer(body, "recurring_month"));
        }
        if (body.containsKey("recurring_day")) {
            c.setRecurringDay(Args.integer(body, "recurring_day"));
        }
    }

    private Specification<Countdown> spec(Map<String, String> query) {
        return (root, q, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            String type = QuerySupport.param(query, "type");
            String direction = QuerySupport.param(query, "direction");
            String search = QuerySupport.param(query, "search");
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (direction != null) {
                predicates.add(cb.equal(root.get("direction"), direction));
            }
            if (search != null) {
                String pattern = "%" + search.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("description")), pattern)));
            }
            return predicates.isEmpty() ? cb.conjunction() : cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    private Countdown find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "重要日不存在"));
    }

    private void requireStaff(AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        if (!user.isStaff()) {
            throw ApiException.forbidden("仅管理员可操作重要日");
        }
    }
}
