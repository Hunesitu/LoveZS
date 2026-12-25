package com.lovezs.service;

import com.lovezs.common.ApiException;
import com.lovezs.common.Args;
import com.lovezs.common.PageResponse;
import com.lovezs.common.QuerySupport;
import com.lovezs.config.AppProperties;
import com.lovezs.dto.Views;
import com.lovezs.entity.Album;
import com.lovezs.entity.Photo;
import com.lovezs.repository.AlbumRepository;
import com.lovezs.repository.CascadeDeleteDao;
import com.lovezs.repository.PhotoRepository;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PhotoService {

    private final PhotoRepository repository;
    private final AlbumRepository albumRepository;
    private final MediaService mediaService;
    private final AppProperties properties;
    private final Views views;
    private final CascadeDeleteDao cascadeDeleteDao;

    private static final Map<String, String> ORDERING = Map.of("created_at", "createdAt");
    private static final long MAX_IMAGE = 10L * 1024 * 1024;
    private static final long MAX_VIDEO = 100L * 1024 * 1024;

    public Map<String, Object> list(Map<String, String> query, HttpServletRequest request) {
        int page = QuerySupport.page(query);
        int size = QuerySupport.pageSize(query, properties);
        Sort sort = QuerySupport.ordering(query, ORDERING, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Photo> result = repository.findAll(spec(query), PageRequest.of(page - 1, size, sort));
        List<Map<String, Object>> items = result.getContent().stream()
                .map(p -> views.photo(p, false)).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("photos", items);
        return PageResponse.of(result.getTotalElements(), page, size, payload, request);
    }

    public Map<String, Object> retrieve(Long id) {
        return Map.of("photo", views.photo(find(id), true));
    }

    /** PhotoViewSet.create is DRF's default: raw serializer data, HTTP 201 (no envelope). */
    @Transactional
    public Map<String, Object> create(Map<String, Object> body, AuthUser user) {
        Photo p = new Photo();
        apply(p, body, true);
        p.setCreatedById(user == null ? null : user.getId());
        Instant now = Instant.now();
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        repository.save(p);
        return views.photo(p, true);
    }

    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body, boolean partial, AuthUser user) {
        Photo p = find(id);
        // Django's IsOwnerOrReadOnly guards PUT/PATCH as well as DELETE.
        assertCanWrite(p, user);
        apply(p, body, !partial);
        p.setUpdatedAt(Instant.now());
        repository.save(p);
        return views.photo(p, true);
    }

    @Transactional
    public void delete(Long id, AuthUser user) {
        Photo p = find(id);
        assertCanWrite(p, user);
        String filename = p.getFilename();
        // DiaryPhoto.photo is on_delete=CASCADE in Django but NO ACTION in PostgreSQL.
        cascadeDeleteDao.deletePhotoDependents(id);
        repository.delete(p);
        scheduleFileCleanup(filename);
    }

    private void scheduleFileCleanup(String filename) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    mediaService.deleteMediaFiles(filename);
                }
            });
        } else {
            mediaService.deleteMediaFiles(filename);
        }
    }

    public record UploadResult(String message, Map<String, Object> data) {
    }

    /** POST /api/photos/upload/ — multipart field name is "photos". */
    @Transactional
    public UploadResult upload(MultipartFile[] files) {
        return upload(files, null);
    }

    /** POST /api/photos/upload/ — multipart field name is "photos". */
    @Transactional
    public UploadResult upload(MultipartFile[] files, AuthUser user) {
        if (files == null || files.length == 0 || Arrays.stream(files).allMatch(MultipartFile::isEmpty)) {
            throw ApiException.badRequest("没有上传文件");
        }
        Album album = albumRepository.findFirstByIsDefaultTrue().orElseGet(() -> {
            Album created = new Album();
            created.setName("默认相册");
            created.setDescription("");
            created.setCoverPhoto("");
            created.setIsDefault(true);
            created.setCreatedAt(Instant.now());
            created.setUpdatedAt(Instant.now());
            return albumRepository.save(created);
        });

        List<Photo> photos = new ArrayList<>();
        int imageCount = 0;
        int videoCount = 0;
        for (MultipartFile file : files) {
            if (file.isEmpty()) {
                continue;
            }
            String contentType = file.getContentType();
            if (!MediaService.isAllowed(contentType)) {
                throw ApiException.badRequest("仅支持图片或视频文件上传");
            }
            boolean image = MediaService.isImage(contentType);
            long limit = image ? MAX_IMAGE : MAX_VIDEO;
            if (file.getSize() > limit) {
                throw ApiException.badRequest("文件大小不能超过 " + (image ? "10MB" : "100MB"));
            }

            MediaService.Stored stored;
            try {
                stored = mediaService.store(file);
            } catch (IOException ex) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "文件保存失败");
            }
            String filename = stored.filename();
            if (image && MediaService.isHeif(filename) && stored.compressedUrl().isEmpty()) {
                mediaService.deleteMediaFiles(filename);
                throw ApiException.badRequest(
                        "HEIC 图片转换失败，请改用 JPG/PNG，或联系管理员检查图片转码组件");
            }

            Photo p = new Photo();
            p.setFilename(filename);
            p.setOriginalName(file.getOriginalFilename() == null ? filename : file.getOriginalFilename());
            p.setPath(stored.path());
            p.setUrl(stored.url());
            p.setSize(file.getSize());
            p.setMimetype(contentType);
            p.setAlbumId(album.getId());
            p.setDescription("");
            p.setCompressedUrl(stored.compressedUrl());
            p.setCreatedAt(Instant.now());
            p.setUpdatedAt(Instant.now());
            p.setCreatedById(user == null ? null : user.getId());
            repository.save(p);
            photos.add(p);
            if (image) {
                imageCount++;
            } else {
                videoCount++;
            }
        }

        List<String> parts = new ArrayList<>();
        if (imageCount > 0) {
            parts.add(imageCount + " 张图片");
        }
        if (videoCount > 0) {
            parts.add(videoCount + " 个视频");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("photos", photos.stream().map(p -> views.photo(p, true)).toList());
        return new UploadResult("成功上传 " + String.join("、", parts), payload);
    }

    private void apply(Photo p, Map<String, Object> body, boolean create) {
        if (create || body.containsKey("filename")) {
            p.setFilename(Args.strOr(body, "", "filename"));
        }
        if (create || body.containsKey("original_name")) {
            p.setOriginalName(Args.strOr(body, "", "original_name"));
        }
        if (body.containsKey("path")) {
            p.setPath(Args.strOr(body, "", "path"));
        } else if (create) {
            p.setPath("");
        }
        if (body.containsKey("url")) {
            p.setUrl(Args.strOr(body, "", "url"));
        } else if (create) {
            p.setUrl("");
        }
        if (body.containsKey("size")) {
            p.setSize(Args.lng(body, "size"));
        } else if (create) {
            p.setSize(0L);
        }
        if (body.containsKey("mimetype")) {
            p.setMimetype(Args.strOr(body, "", "mimetype"));
        } else if (create) {
            p.setMimetype("");
        }
        Long albumId = Args.lng(body, "album");
        if (albumId != null) {
            p.setAlbumId(albumId);
        } else if (create) {
            throw ApiException.badRequest("album 不能为空");
        }
        if (body.containsKey("description")) {
            p.setDescription(Args.strOr(body, "", "description"));
        } else if (create) {
            p.setDescription("");
        }
        if (body.containsKey("compressed_url")) {
            p.setCompressedUrl(Args.strOr(body, "", "compressed_url"));
        } else if (create) {
            p.setCompressedUrl("");
        }
    }

    private Specification<Photo> spec(Map<String, String> query) {
        return (root, q, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            String album = QuerySupport.param(query, "album");
            String search = QuerySupport.param(query, "search");
            if (album != null) {
                try {
                    predicates.add(cb.equal(root.get("albumId"), Long.parseLong(album)));
                } catch (NumberFormatException ignored) {
                    // Django's filter backend ignores invalid values here.
                }
            }
            if (search != null) {
                String pattern = "%" + search.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("originalName")), pattern),
                        cb.like(cb.lower(root.get("description")), pattern)));
            }
            return predicates.isEmpty() ? cb.conjunction()
                    : cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    private Photo find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "照片不存在"));
    }

    private void assertCanWrite(Photo p, AuthUser user) {
        if (user == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        if (user.isStaff() || Objects.equals(p.getCreatedById(), user.getId())) {
            return;
        }
        throw ApiException.forbidden("只能修改自己的照片");
    }
}
