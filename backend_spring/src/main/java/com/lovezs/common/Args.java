package com.lovezs.common;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Tolerant extraction helpers for DRF-style flexible JSON bodies. */
public final class Args {

    private Args() {
    }

    public static Object any(Map<String, Object> body, String... keys) {
        if (body == null) {
            return null;
        }
        for (String key : keys) {
            if (body.containsKey(key)) {
                return body.get(key);
            }
        }
        return null;
    }

    public static String str(Map<String, Object> body, String... keys) {
        Object value = any(body, keys);
        return value == null ? null : String.valueOf(value);
    }

    public static String strOr(Map<String, Object> body, String fallback, String... keys) {
        String value = str(body, keys);
        return value == null || value.isBlank() ? fallback : value;
    }

    public static Integer integer(Map<String, Object> body, String... keys) {
        Object value = any(body, keys);
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static Long lng(Map<String, Object> body, String... keys) {
        Object value = any(body, keys);
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static Boolean bool(Map<String, Object> body, boolean fallback, String... keys) {
        Object value = any(body, keys);
        if (value == null || String.valueOf(value).isBlank()) {
            return fallback;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        String text = String.valueOf(value).trim().toLowerCase();
        if ("true".equals(text) || "1".equals(text) || "yes".equals(text)) {
            return true;
        }
        if ("false".equals(text) || "0".equals(text) || "no".equals(text)) {
            return false;
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Map<String, Object> body, String... keys) {
        Object value = any(body, keys);
        if (value == null) {
            return new ArrayList<>();
        }
        if (value instanceof Collection<?> collection) {
            return new ArrayList<>(collection);
        }
        if (value instanceof Object[] array) {
            return List.of(array);
        }
        return new ArrayList<>(List.of(value));
    }

    public static List<Long> longList(Map<String, Object> body, String... keys) {
        List<Long> result = new ArrayList<>();
        for (Object item : list(body, keys)) {
            if (item == null) {
                continue;
            }
            try {
                result.add(item instanceof Number n ? n.longValue()
                        : Long.parseLong(String.valueOf(item).trim()));
            } catch (NumberFormatException ignored) {
                // Django silently skips invalid photo ids.
            }
        }
        return result;
    }

    public static List<String> stringList(Map<String, Object> body, String... keys) {
        List<String> result = new ArrayList<>();
        for (Object item : list(body, keys)) {
            if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }
}
