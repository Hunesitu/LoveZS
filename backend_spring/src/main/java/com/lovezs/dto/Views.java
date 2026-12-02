package com.lovezs.dto;

import com.lovezs.config.AppProperties;
import com.lovezs.entity.*;
import com.lovezs.repository.*;
import com.lovezs.service.game.GameHints;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Reproduces DRF serializers field-for-field.
 *
 * <p>We build LinkedHashMap payloads instead of serializing JPA entities: Jackson's
 * SNAKE_CASE strategy mangles boolean properties such as is_public / is_favorited
 * (bean getters drop the "is" prefix). Explicit maps also make the API contract
 * reviewable side-by-side with backend_django/lovezs/serializers.py.
 */
@Component
@RequiredArgsConstructor
public class Views {

    private final UserRepository userRepository;
    private final AlbumRepository albumRepository;
    private final PhotoRepository photoRepository;
    private final DiaryPhotoRepository diaryPhotoRepository;
    private final DiaryFavoriteRepository favoriteRepository;
    private final DiaryCommentRepository commentRepository;
    private final GameGuessRepository gameGuessRepository;
    private final AppProperties properties;

    // ---------------------------------------------------------------- user

    public Map<String, Object> user(UserEntity u) {
        if (u == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("username", u.getUsername());
        m.put("email", u.getEmail());
        m.put("first_name", u.getFirstName());
        m.put("last_name", u.getLastName());
        m.put("is_staff", Boolean.TRUE.equals(u.getIsStaff()));
        m.put("date_joined", iso(u.getDateJoined()));
        return m;
    }

    public Map<String, Object> userBasic(Integer id) {
        if (id == null) {
            return null;
        }
        return userRepository.findById(id).map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", u.getId());
            m.put("username", u.getUsername());
            m.put("email", u.getEmail());
            return m;
        }).orElse(null);
    }

    // ---------------------------------------------------------------- album

    public Map<String, Object> album(Album a) {
        if (a == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.getId());
        m.put("name", a.getName());
        m.put("description", a.getDescription());
        m.put("cover_photo", a.getCoverPhoto());
        m.put("is_default", Boolean.TRUE.equals(a.getIsDefault()));
        m.put("photo_count", photoRepository.countByAlbumId(a.getId()));
        m.put("created_by", a.getCreatedById());
        m.put("created_by_details", userBasic(a.getCreatedById()));
        m.put("created_at", iso(a.getCreatedAt()));
        m.put("updated_at", iso(a.getUpdatedAt()));
        return m;
    }

    // ---------------------------------------------------------------- photo

    public Map<String, Object> photo(Photo p, boolean full) {
        if (p == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("filename", p.getFilename());
        m.put("original_name", p.getOriginalName());
        if (full) {
            m.put("path", p.getPath());
        }
        m.put("url", p.getUrl());
        if (full) {
            m.put("size", p.getSize());
            m.put("size_formatted", sizeFormatted(p.getSize()));
        } else {
            m.put("size_formatted", sizeFormatted(p.getSize()));
        }
        m.put("mimetype", p.getMimetype());
        m.put("album", p.getAlbumId());
        if (full) {
            m.put("album_details", albumRepository.findById(p.getAlbumId())
                    .map(this::album).orElse(null));
        }
        m.put("description", p.getDescription());
        if (full) {
            m.put("location", p.getLocation());
            m.put("exif", p.getExif());
        }
        m.put("compressed_url", p.getCompressedUrl());
        m.put("thumbnail_url", thumbnailUrl(p));
        if (full) {
            m.put("created_by", p.getCreatedById());
            m.put("created_by_details", userBasic(p.getCreatedById()));
            m.put("updated_at", iso(p.getUpdatedAt()));
        }
        m.put("created_at", iso(p.getCreatedAt()));
        return m;
    }

    // ---------------------------------------------------------------- diary

    public Map<String, Object> diary(Diary d, Integer viewerId, boolean full) {
        if (d == null) {
            return null;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("title", d.getTitle());
        m.put("content", d.getContent());
        m.put("mood", d.getMood());
        m.put("category", d.getCategory());
        m.put("date", d.getDate() == null ? null : d.getDate().toString());
        m.put("formatted_date", d.getDate() == null ? null : d.getDate().toString());
        m.put("is_public", Boolean.TRUE.equals(d.getIsPublic()));
        m.put("is_pinned", Boolean.TRUE.equals(d.getIsPinned()));
        m.put("is_favorited", viewerId != null
                && favoriteRepository.existsByUserIdAndDiaryId(viewerId, d.getId()));
        m.put("attached_photos", attachedPhotos(d.getId(), full));
        m.put("word_count", wordCount(d.getContent()));
        if (!full) {
            m.put("photo_count", diaryPhotoRepository.countByDiaryId(d.getId()));
        }
        m.put("created_by", d.getCreatedById());
        m.put("created_by_details", userBasic(d.getCreatedById()));
        if (full) {
            m.put("comments", comments(d.getId()));
            m.put("updated_at", iso(d.getUpdatedAt()));
        }
        m.put("created_at", iso(d.getCreatedAt()));
        return m;
    }

    private List<Map<String, Object>> attachedPhotos(Long diaryId, boolean full) {
        List<DiaryPhoto> links = diaryPhotoRepository.findByDiaryIdOrderByPositionAscIdAsc(diaryId);
        if (links.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> ids = links.stream().map(DiaryPhoto::getPhotoId).toList();
        Map<Long, Photo> byId = new HashMap<>();
        photoRepository.findAllByIdIn(ids).forEach(p -> byId.put(p.getId(), p));
        List<Map<String, Object>> result = new ArrayList<>();
        for (DiaryPhoto link : links) {
            Photo photo = byId.get(link.getPhotoId());
            if (photo != null) {
                result.add(photo(photo, full));
            }
        }
        return result;
    }

    public List<Map<String, Object>> comments(Long diaryId) {
        List<DiaryComment> all = commentRepository.findByDiaryId(diaryId);
        Map<Long, List<DiaryComment>> byParent = new HashMap<>();
        for (DiaryComment c : all) {
            if (c.getParentId() != null) {
                byParent.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(c);
            }
        }
        Comparator<DiaryComment> newest = Comparator
                .comparing(DiaryComment::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .reversed();
        List<DiaryComment> topLevel = all.stream()
                .filter(c -> c.getParentId() == null)
                .sorted(newest)
                .toList();
        List<Map<String, Object>> result = new ArrayList<>();
        for (DiaryComment c : topLevel) {
            List<DiaryComment> replies = byParent.getOrDefault(c.getId(), new ArrayList<>());
            replies.sort(newest);
            result.add(comment(c, replies));
        }
        return result;
    }

    public Map<String, Object> comment(DiaryComment c, boolean includeReplies) {
        return comment(c, includeReplies ? new ArrayList<>() : null);
    }

    private Map<String, Object> comment(DiaryComment c, List<DiaryComment> replies) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("content", c.getContent());
        m.put("parent", c.getParentId());
        m.put("created_by", c.getCreatedById());
        m.put("created_by_details", userBasic(c.getCreatedById()));
        m.put("created_at", iso(c.getCreatedAt()));
        if (replies != null) {
            // DiaryCommentSerializer always emits "replies", even when empty;
            // DiaryCommentReplySerializer (nested) does NOT emit it.
            List<Map<String, Object>> nested = new ArrayList<>();
            for (DiaryComment reply : replies) {
                nested.add(comment(reply, null));
            }
            m.put("replies", nested);
        }
        return m;
    }

    // ---------------------------------------------------------------- countdown

    public Map<String, Object> countdown(Countdown c, boolean full) {
        if (c == null) {
            return null;
        }
        int days = days(c);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("title", c.getTitle());
        if (full) {
            m.put("description", c.getDescription());
        }
        m.put("target_date", c.getTargetDate() == null ? null : c.getTargetDate().toString());
        if (full) {
            m.put("formatted_target_date", c.getTargetDate() == null ? null : c.getTargetDate().toString());
        }
        m.put("type", c.getType());
        m.put("direction", c.getDirection());
        m.put("is_recurring", Boolean.TRUE.equals(c.getIsRecurring()));
        m.put("recurring_type", c.getRecurringType());
        m.put("recurring_month", c.getRecurringMonth());
        m.put("recurring_day", c.getRecurringDay());
        m.put("days", days);
        m.put("absolute_days", Math.abs(days));
        m.put("status", status(c, days));
        if (full) {
            m.put("created_by", c.getCreatedById());
            m.put("created_by_details", userBasic(c.getCreatedById()));
            m.put("created_at", iso(c.getCreatedAt()));
            m.put("updated_at", iso(c.getUpdatedAt()));
        }
        return m;
    }

    private int days(Countdown c) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (Boolean.TRUE.equals(c.getIsRecurring()) && "yearly".equals(c.getRecurringType())
                && c.getRecurringMonth() != null && c.getRecurringDay() != null) {
            int month = c.getRecurringMonth();
            int day = c.getRecurringDay();
            LocalDate thisYear = safeDate(today.getYear(), month, day);
            LocalDate nextYear = safeDate(today.getYear() + 1, month, day);
            LocalDate target = thisYear.isBefore(today) ? nextYear : thisYear;
            return (int) ChronoUnit.DAYS.between(today, target);
        }
        int diff = (int) ChronoUnit.DAYS.between(today, c.getTargetDate());
        if ("countup".equals(c.getDirection())) {
            diff -= 1;
        }
        return diff;
    }

    private LocalDate safeDate(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (Exception ex) {
            // Django falls back to the 28th for invalid dates such as Feb 30.
            return LocalDate.of(year, month, 28);
        }
    }

    private String status(Countdown c, int days) {
        if ("countup".equals(c.getDirection())) {
            if (days <= -365) {
                return "long-time";
            }
            if (days <= -30) {
                return "month";
            }
            return "recent";
        }
        if (days <= 0) {
            return "today";
        }
        if (days <= 7) {
            return "urgent";
        }
        if (days <= 30) {
            return "soon";
        }
        return "upcoming";
    }

    // ---------------------------------------------------------------- notification

    public Map<String, Object> notification(Notification n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", n.getId());
        m.put("type", n.getType());
        m.put("title", n.getTitle());
        m.put("content", n.getContent());
        m.put("from_user", n.getFromUserId());
        m.put("from_user_details", userBasic(n.getFromUserId()));
        m.put("diary", n.getDiaryId());
        m.put("comment", n.getCommentId());
        m.put("is_read", Boolean.TRUE.equals(n.getIsRead()));
        m.put("created_at", iso(n.getCreatedAt()));
        return m;
    }

    // ---------------------------------------------------------------- game room

    public Map<String, Object> room(GameRoom room, UserEntity viewer, Integer side) {
        Integer opponentSide = side == null ? null : 3 - side;
        Map<String, Object> opponent;
        if (room.isPve()) {
            opponent = new LinkedHashMap<>();
            opponent.put("computer", true);
            opponent.put("username", "电脑");
        } else {
            Integer opponentId = side != null && side == 1 ? room.getPlayer2Id() : room.getPlayer1Id();
            opponent = opponentId == null ? null : userRepository.findById(opponentId).map(u -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("computer", false);
                m.put("id", u.getId());
                m.put("username", username(u));
                return m;
            }).orElse(null);
        }

        List<GameGuess> guesses = gameGuessRepository.findByRoomIdOrderByIdAsc(room.getId());
        List<Map<String, Object>> guessMaps = new ArrayList<>();
        int myCount = 0;
        int opponentCount = 0;
        for (GameGuess g : guesses) {
            boolean mine = side != null && Objects.equals(g.getSide(), side);
            Map<String, Object> gm = new LinkedHashMap<>();
            gm.put("side", g.getSide());
            gm.put("guess", g.getGuess());
            gm.put("hits", g.getHits());
            gm.put("is_mine", mine);
            gm.put("created_at", iso(g.getCreatedAt()));
            gm.put("hint", mine ? "" : GameHints.opponentHint(g.getHits(), g.getId()));
            guessMaps.add(gm);
            if (mine) {
                myCount++;
            } else if (opponentSide != null && Objects.equals(g.getSide(), opponentSide)) {
                opponentCount++;
            }
        }

        int duration = 0;
        if (room.getStartedAt() != null) {
            Instant finished = room.getFinishedAt() == null ? Instant.now() : room.getFinishedAt();
            duration = (int) Math.max(0, ChronoUnit.SECONDS.between(room.getStartedAt(), finished));
        }

        Map<String, Object> result = null;
        if ("finished".equals(room.getStatus()) && room.getWinnerSide() != null) {
            String winnerName;
            if (room.isPve()) {
                winnerName = room.getWinnerSide() == 2 ? "电脑"
                        : userRepository.findById(room.getPlayer1Id()).map(this::username).orElse("");
            } else {
                Integer winnerId = room.getWinnerSide() == 1 ? room.getPlayer1Id() : room.getPlayer2Id();
                winnerName = winnerId == null ? ""
                        : userRepository.findById(winnerId).map(this::username).orElse("");
            }
            result = new LinkedHashMap<>();
            result.put("winner_side", room.getWinnerSide());
            result.put("i_won", side != null && Objects.equals(room.getWinnerSide(), side));
            result.put("winner_name", winnerName);
        }

        String mySecret = side == null ? "" : nullToEmpty(room.mySecret(side));
        String opponentSecret = side == null ? "" : nullToEmpty(side == 1 ? room.getP2Secret() : room.getP1Secret());
        boolean mySecretSet = !mySecret.isEmpty();
        boolean opponentSecretSet = !opponentSecret.isEmpty();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", room.getId());
        m.put("mode", room.getMode());
        m.put("difficulty", room.getDifficulty());
        m.put("status", room.getStatus());
        m.put("my_side", side);
        m.put("turn_side", room.getTurn());
        m.put("my_turn", "playing".equals(room.getStatus()) && Objects.equals(room.getTurn(), side));
        m.put("me", userBrief(viewer));
        m.put("opponent", opponent);
        m.put("my_secret", mySecret);
        m.put("opponent_secret", "finished".equals(room.getStatus()) ? opponentSecret : "");
        m.put("my_secret_set", mySecretSet);
        m.put("opponent_secret_set", opponentSecretSet);
        m.put("guesses", guessMaps);
        m.put("my_guess_count", myCount);
        m.put("opponent_guess_count", opponentCount);
        m.put("result", result);
        m.put("created_at", iso(room.getCreatedAt()));
        m.put("started_at", iso(room.getStartedAt()));
        m.put("finished_at", iso(room.getFinishedAt()));
        m.put("duration_seconds", duration);
        return m;
    }

    public String username(UserEntity u) {
        if (u == null) {
            return "";
        }
        if (u.getUsername() != null && !u.getUsername().isBlank()) {
            return u.getUsername();
        }
        if (u.getEmail() != null && !u.getEmail().isBlank()) {
            return u.getEmail();
        }
        return "用户" + u.getId();
    }

    private Map<String, Object> userBrief(UserEntity u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u == null ? null : u.getId());
        m.put("username", username(u));
        return m;
    }

    // ---------------------------------------------------------------- helpers

    public String thumbnailUrl(Photo p) {
        String filename = p.getFilename();
        String mimetype = p.getMimetype();
        if (filename == null || filename.isEmpty() || mimetype == null || !mimetype.startsWith("image/")) {
            return "";
        }
        String prefix = properties.getMedia().getUrlPrefix();
        Path root = Paths.get(properties.getMedia().getRoot()).toAbsolutePath();
        String base = filename.contains(".") ? filename.substring(0, filename.lastIndexOf('.')) : filename;
        String webp = base + ".webp";
        if (Files.exists(root.resolve("thumbnails").resolve(webp))) {
            return prefix + "thumbnails/" + webp;
        }
        if (Files.exists(root.resolve("thumbnails").resolve(filename))) {
            return prefix + "thumbnails/" + filename;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".heic") || lower.endsWith(".heif") || lower.endsWith(".hif")) {
            return "";
        }
        return prefix + "thumbnails/" + filename;
    }

    public static String iso(Instant instant) {
        return instant == null ? null : DateTimeFormatter.ISO_INSTANT.format(instant);
    }

    public static String sizeFormatted(Long size) {
        if (size == null || size == 0) {
            return "0 Byte";
        }
        String[] units = {"Bytes", "KB", "MB", "GB"};
        int i = (int) Math.floor(Math.log(size) / Math.log(1024));
        i = Math.min(i, units.length - 1);
        double value = size / Math.pow(1024, i);
        return Math.round(value * 100) / 100.0 + " " + units[i];
    }

    public static int wordCount(String content) {
        if (content == null || content.isBlank()) {
            return 0;
        }
        return content.trim().split("\\s+").length;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
