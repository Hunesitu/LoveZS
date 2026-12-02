package com.lovezs.service;

import com.lovezs.common.*;
import com.lovezs.config.AppProperties;
import com.lovezs.dto.Views;
import com.lovezs.entity.*;
import com.lovezs.repository.*;
import com.lovezs.security.AuthUser;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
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
import java.util.*;

@Service
@RequiredArgsConstructor
public class DiaryService {

    private final DiaryRepository diaryRepository;
    private final DiaryPhotoRepository diaryPhotoRepository;
    private final DiaryTagRepository diaryTagRepository;
    private final DiaryFavoriteRepository favoriteRepository;
    private final DiaryCommentRepository commentRepository;
    private final PhotoRepository photoRepository;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final AppProperties properties;
    private final Views views;
    private final CascadeDeleteDao cascadeDeleteDao;

    private static final Map<String, String> ORDERING = Map.of(
            "date", "date",
            "created_at", "createdAt",
            "is_pinned", "isPinned");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "isPinned")
            .and(Sort.by(Sort.Direction.DESC, "createdAt"));

    // ---------------------------------------------------------------- list / retrieve

    public Map<String, Object> list(Map<String, String> query, AuthUser viewer,
                                    HttpServletRequest request) {
        int page = QuerySupport.page(query);
        int size = QuerySupport.pageSize(query, properties);
        Sort sort = QuerySupport.ordering(query, ORDERING, DEFAULT_SORT);
        Page<Diary> result = diaryRepository.findAll(spec(query, viewer),
                PageRequest.of(page - 1, size, sort));
        Integer viewerId = viewer == null ? null : viewer.getId();
        List<Map<String, Object>> items = result.getContent().stream()
                .map(d -> views.diary(d, viewerId, false)).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("diaries", items);
        return PageResponse.of(result.getTotalElements(), page, size, payload, request);
    }

    public Map<String, Object> retrieve(Long id, AuthUser viewer) {
        return Map.of("diary", views.diary(getVisible(id, viewer),
                viewer == null ? null : viewer.getId(), true));
    }

    // ---------------------------------------------------------------- create / update / delete

    @Transactional
    public Map<String, Object> create(Map<String, Object> body, AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        Diary d = new Diary();
        apply(d, body, true);
        d.setCreatedById(user.getId());
        Instant now = Instant.now();
        d.setCreatedAt(now);
        d.setUpdatedAt(now);
        diaryRepository.save(d);

        replacePhotos(d.getId(), Args.longList(body, "photo_ids", "photoIds"));
        replaceTags(d.getId(), Args.stringList(body, "tags"));

        notifyNewDiary(d, user);
        return Map.of("diary", views.diary(d, user.getId(), true));
    }

    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body, AuthUser user, boolean partial) {
        Diary d = getVisible(id, user);
        assertCanWrite(d, user);
        apply(d, body, !partial);
        d.setUpdatedAt(Instant.now());
        diaryRepository.save(d);

        if (body.containsKey("photo_ids") || body.containsKey("photoIds")) {
            replacePhotos(d.getId(), Args.longList(body, "photo_ids", "photoIds"));
        }
        if (body.containsKey("tags")) {
            replaceTags(d.getId(), Args.stringList(body, "tags"));
        }
        return Map.of("diary", views.diary(d, user.getId(), true));
    }

    @Transactional
    public void delete(Long id, AuthUser user) {
        Diary d = getVisible(id, user);
        assertCanWrite(d, user);
        // Django CASCADEs these five dependent tables; PostgreSQL declares the
        // FKs as NO ACTION, so clear them first (see CascadeDeleteDao).
        cascadeDeleteDao.deleteDiaryDependents(id);
        diaryRepository.delete(d);
    }

    private void apply(Diary d, Map<String, Object> body, boolean create) {
        if (create || body.containsKey("title")) {
            String title = Args.str(body, "title");
            if (title == null || title.isBlank()) {
                throw ApiException.badRequest("标题不能为空");
            }
            d.setTitle(title);
        }
        if (create || body.containsKey("category")) {
            String category = Args.str(body, "category");
            if (category == null || category.isBlank()) {
                throw ApiException.badRequest("分类不能为空");
            }
            d.setCategory(category);
        }
        if (body.containsKey("content")) {
            d.setContent(Args.strOr(body, "", "content"));
        } else if (create) {
            d.setContent("");
        }
        if (body.containsKey("mood")) {
            d.setMood(Args.strOr(body, "happy", "mood"));
        } else if (create) {
            d.setMood("happy");
        }
        if (body.containsKey("date")) {
            String raw = Args.str(body, "date");
            if (raw == null || raw.isBlank()) {
                d.setDate(LocalDate.now(ZoneOffset.UTC));
            } else {
                try {
                    d.setDate(LocalDate.parse(raw.length() > 10 ? raw.substring(0, 10) : raw));
                } catch (Exception ex) {
                    throw ApiException.badRequest("日期格式应为 YYYY-MM-DD");
                }
            }
        } else if (create) {
            d.setDate(LocalDate.now(ZoneOffset.UTC));
        }
        if (body.containsKey("is_public")) {
            d.setIsPublic(Args.bool(body, true, "is_public"));
        } else if (create) {
            d.setIsPublic(true);
        }
        if (create) {
            d.setIsPinned(false);
        }
    }

    private void replacePhotos(Long diaryId, List<Long> photoIds) {
        diaryPhotoRepository.deleteByDiaryId(diaryId);
        int position = 0;
        for (Long photoId : photoIds) {
            if (!photoRepository.existsById(photoId)) {
                // Django silently skips missing photos.
                continue;
            }
            DiaryPhoto link = new DiaryPhoto();
            link.setDiaryId(diaryId);
            link.setPhotoId(photoId);
            link.setPosition(position++);
            link.setAttachedAt(Instant.now());
            if (!diaryPhotoRepository.existsByDiaryIdAndPhotoId(diaryId, photoId)) {
                diaryPhotoRepository.save(link);
            }
        }
    }

    private void replaceTags(Long diaryId, List<String> tags) {
        diaryTagRepository.deleteByDiaryId(diaryId);
        Set<String> seen = new HashSet<>();
        for (String tag : tags) {
            String cleaned = tag.trim();
            if (cleaned.isEmpty() || !seen.add(cleaned)) {
                continue;
            }
            DiaryTag t = new DiaryTag();
            t.setDiaryId(diaryId);
            t.setTag(cleaned.length() > 20 ? cleaned.substring(0, 20) : cleaned);
            diaryTagRepository.save(t);
        }
    }

    private void notifyNewDiary(Diary d, AuthUser user) {
        Instant now = Instant.now();
        for (UserEntity recipient : userRepository.findOtherUsers(user.getId())) {
            Notification n = new Notification();
            n.setUserId(recipient.getId());
            n.setType("diary_created");
            n.setTitle(user.getUsername() + " 发表了新日记");
            n.setContent(d.getTitle());
            n.setFromUserId(user.getId());
            n.setDiaryId(d.getId());
            n.setIsRead(false);
            n.setCreatedAt(now);
            notificationRepository.save(n);
        }
    }

    // ---------------------------------------------------------------- metadata

    public Map<String, Object> categories() {
        return Map.of("categories", diaryRepository.findDistinctCategories());
    }

    public Map<String, Object> tags() {
        return Map.of("tags", diaryTagRepository.findDistinctTags());
    }

    // ---------------------------------------------------------------- photos

    @Transactional
    public void attachPhotos(Long diaryId, List<Long> photoIds, AuthUser user) {
        Diary d = getVisible(diaryId, user);
        assertCanWrite(d, user);
        int next = (int) diaryPhotoRepository.countByDiaryId(diaryId);
        int offset = 0;
        for (Long photoId : photoIds) {
            if (!photoRepository.existsById(photoId)) {
                throw ApiException.notFound("照片 ID " + photoId + " 不存在");
            }
            if (!diaryPhotoRepository.existsByDiaryIdAndPhotoId(diaryId, photoId)) {
                DiaryPhoto link = new DiaryPhoto();
                link.setDiaryId(diaryId);
                link.setPhotoId(photoId);
                link.setPosition(next + offset);
                link.setAttachedAt(Instant.now());
                diaryPhotoRepository.save(link);
            }
            offset++;
        }
    }

    @Transactional
    public void removePhoto(Long diaryId, Long photoId, AuthUser user) {
        Diary d = getVisible(diaryId, user);
        assertCanWrite(d, user);
        DiaryPhoto link = diaryPhotoRepository.findByDiaryIdAndPhotoId(diaryId, photoId)
                .orElseThrow(() -> ApiException.notFound("照片关联不存在"));
        diaryPhotoRepository.delete(link);
    }

    // ---------------------------------------------------------------- comments

    public Map<String, Object> comments(Long id, AuthUser viewer) {
        getVisible(id, viewer);
        return Map.of("comments", views.comments(id));
    }

    @Transactional
    public Map<String, Object> addComment(Long id, Map<String, Object> body, AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        Diary diary = getVisible(id, user);
        String content = Args.strOr(body, "", "content");
        if (content.isBlank()) {
            throw ApiException.badRequest("评论内容不能为空");
        }
        Long parentId = null;
        Long requestedParent = Args.lng(body, "parent");
        if (requestedParent != null) {
            DiaryComment parent = commentRepository.findById(requestedParent)
                    .filter(c -> Objects.equals(c.getDiaryId(), id))
                    .orElseThrow(() -> ApiException.notFound("父评论不存在"));
            // Only one nesting level: replying to a reply attaches to its top-level parent.
            parentId = parent.getParentId() == null ? parent.getId() : parent.getParentId();
        }
        DiaryComment c = new DiaryComment();
        c.setDiaryId(id);
        c.setParentId(parentId);
        c.setContent(content);
        c.setCreatedById(user.getId());
        c.setCreatedAt(Instant.now());
        commentRepository.save(c);

        if (diary.getCreatedById() != null && !diary.getCreatedById().equals(user.getId())) {
            Notification n = new Notification();
            n.setUserId(diary.getCreatedById());
            n.setType("diary_comment");
            n.setTitle(user.getUsername() + " 评论了你的日记");
            n.setContent(content.substring(0, Math.min(100, content.length())));
            n.setFromUserId(user.getId());
            n.setDiaryId(diary.getId());
            n.setCommentId(c.getId());
            n.setIsRead(false);
            n.setCreatedAt(Instant.now());
            notificationRepository.save(n);
        }
        return Map.of("comment", views.comment(c, true));
    }

    @Transactional
    public void deleteComment(Long diaryId, Long commentId, AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        getVisible(diaryId, user);
        DiaryComment c = commentRepository.findById(commentId)
                .filter(x -> Objects.equals(x.getDiaryId(), diaryId))
                .orElseThrow(() -> ApiException.notFound("评论不存在"));
        if (!Objects.equals(c.getCreatedById(), user.getId()) && !user.isStaff()) {
            throw ApiException.forbidden("只能删除自己的评论");
        }
        cascadeDeleteDao.deleteCommentDependents(commentId);
        commentRepository.delete(c);
    }

    // ---------------------------------------------------------------- pin / favorite

    @Transactional
    public Map<String, Object> setPinned(Long id, boolean pinned, AuthUser user) {
        Diary d = getVisible(id, user);
        if (user == null || (!user.isStaff() && !Objects.equals(d.getCreatedById(), user.getId()))) {
            throw ApiException.forbidden(pinned ? "只能置顶自己的日记" : "只能取消置顶自己的日记");
        }
        d.setIsPinned(pinned);
        diaryRepository.save(d);
        return Map.of("diary", views.diary(d, user.getId(), true));
    }

    @Transactional
    public Map<String, Object> setFavorite(Long id, boolean favorite, AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        Diary d = getVisible(id, user);
        if (favorite) {
            if (!favoriteRepository.existsByUserIdAndDiaryId(user.getId(), d.getId())) {
                DiaryFavorite f = new DiaryFavorite();
                f.setUserId(user.getId());
                f.setDiaryId(d.getId());
                f.setCreatedAt(Instant.now());
                favoriteRepository.save(f);
            }
        } else {
            favoriteRepository.deleteByUserIdAndDiaryId(user.getId(), d.getId());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("diary_id", d.getId());
        data.put("is_favorited", favorite);
        return data;
    }

    // ---------------------------------------------------------------- helpers

    private Specification<Diary> spec(Map<String, String> query, AuthUser viewer) {
        return (root, q, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (viewer == null) {
                predicates.add(cb.isTrue(root.get("isPublic")));
            } else if (!viewer.isStaff()) {
                predicates.add(cb.or(cb.isTrue(root.get("isPublic")),
                        cb.equal(root.get("createdById"), viewer.getId())));
            }
            String category = QuerySupport.param(query, "category");
            String mood = QuerySupport.param(query, "mood");
            String date = QuerySupport.param(query, "date");
            String start = QuerySupport.param(query, "startDate");
            String end = QuerySupport.param(query, "endDate");
            String search = QuerySupport.param(query, "search");
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            if (mood != null) {
                predicates.add(cb.equal(root.get("mood"), mood));
            }
            if (date != null) {
                predicates.add(cb.equal(root.get("date"), LocalDate.parse(date)));
            }
            if (start != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("date"), LocalDate.parse(start)));
            }
            if (end != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("date"), LocalDate.parse(end)));
            }
            if (search != null) {
                String pattern = "%" + search.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("title")), pattern),
                        cb.like(cb.lower(root.get("content")), pattern)));
            }
            if (QuerySupport.flag(query, "favorites")) {
                if (viewer == null) {
                    predicates.add(cb.disjunction());
                } else {
                    Subquery<Long> sub = q.subquery(Long.class);
                    var fav = sub.from(DiaryFavorite.class);
                    sub.select(fav.get("diaryId"))
                            .where(cb.equal(fav.get("userId"), viewer.getId()));
                    predicates.add(root.get("id").in(sub));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /** DRF get_object() applies get_queryset(), so invisible diaries yield 404, not 403. */
    private Diary getVisible(Long id, AuthUser viewer) {
        Diary d = diaryRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "日记不存在"));
        if (Boolean.TRUE.equals(d.getIsPublic())) {
            return d;
        }
        if (viewer == null || (!viewer.isStaff() && !Objects.equals(d.getCreatedById(), viewer.getId()))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "日记不存在");
        }
        return d;
    }

    /** IsOwnerOrReadOnly.has_object_permission(). */
    private void assertCanWrite(Diary d, AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        if (user.isStaff() || Objects.equals(d.getCreatedById(), user.getId())) {
            return;
        }
        throw ApiException.forbidden("只能修改自己的日记");
    }
}
