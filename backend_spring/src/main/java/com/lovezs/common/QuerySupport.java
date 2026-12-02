package com.lovezs.common;

import com.lovezs.config.AppProperties;
import org.springframework.data.domain.Sort;

import java.util.Map;

/** Reproduces PageSizePagination (page, page_size, legacy limit, max 50). */
public final class QuerySupport {

    private QuerySupport() {
    }

    public static int page(Map<String, String> query) {
        try {
            int value = Integer.parseInt(query.getOrDefault("page", "1"));
            return Math.max(1, value);
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    public static int pageSize(Map<String, String> query, AppProperties properties) {
        int max = properties.getPagination().getMaxPageSize();
        int fallback = properties.getPagination().getDefaultPageSize();
        // Django's custom PageSizePagination: limit wins over page_size when positive.
        String legacy = query.get("limit");
        if (legacy != null) {
            try {
                int value = Integer.parseInt(legacy);
                if (value > 0) {
                    return Math.min(value, max);
                }
            } catch (NumberFormatException ignored) {
                // fall through to page_size
            }
        }
        String explicit = query.get("page_size");
        if (explicit != null) {
            try {
                return Math.min(Math.max(1, Integer.parseInt(explicit)), max);
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return fallback;
    }

    /** DRF OrderingFilter: comma separated, optional '-' prefix, whitelisted fields. */
    public static Sort ordering(Map<String, String> query, Map<String, String> allowedFields,
                                Sort defaultSort) {
        String raw = query.get("ordering");
        if (raw == null || raw.isBlank()) {
            return defaultSort;
        }
        Sort result = Sort.unsorted();
        for (String token : raw.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            boolean desc = trimmed.startsWith("-");
            String key = desc ? trimmed.substring(1) : trimmed;
            String column = allowedFields.get(key);
            if (column == null) {
                continue;
            }
            result = result.and(Sort.by(desc ? Sort.Direction.DESC : Sort.Direction.ASC, column));
        }
        return result.isUnsorted() ? defaultSort : result;
    }

    public static String param(Map<String, String> query, String key) {
        String value = query.get(key);
        return value == null || value.isBlank() ? null : value;
    }

    public static boolean flag(Map<String, String> query, String key) {
        String value = query.get(key);
        return value != null && ("true".equalsIgnoreCase(value) || "1".equals(value));
    }
}
