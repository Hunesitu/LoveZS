package com.lovezs.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reproduces the Django helpers success_response() / error_response() in views.py.
 *
 * <pre>
 * {"success": true,  "data": {...}, "message": "操作成功"}
 * {"success": false, "message": "..."}
 * </pre>
 *
 * The Vue axios interceptor unwraps any object with success=true and a data key,
 * so the envelope shape must not change.
 */
public final class ApiResponse {

    public static final String DEFAULT_MESSAGE = "操作成功";

    private ApiResponse() {
    }

    public static Map<String, Object> success() {
        return success(null, DEFAULT_MESSAGE);
    }

    public static Map<String, Object> success(String message) {
        return success(null, message);
    }

    public static Map<String, Object> success(Object data) {
        return success(data, DEFAULT_MESSAGE);
    }

    public static Map<String, Object> success(Object data, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        if (data != null) {
            body.put("data", data);
        }
        if (message != null && !message.isEmpty()) {
            body.put("message", message);
        }
        return body;
    }

    public static Map<String, Object> error(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("message", message);
        return body;
    }

    /**
     * Wraps a service payload, extracting an optional dynamic message that the service
     * stashed under a reserved key (used by game endpoints whose message depends on state).
     */
    public static Map<String, Object> successWrapped(Map<String, Object> source) {
        Map<String, Object> data = new LinkedHashMap<>(source);
        Object message = data.remove("__message__");
        return success(data, message == null ? DEFAULT_MESSAGE : String.valueOf(message));
    }

    public static Map<String, Object> errorWithDetails(String message, Object errors) {
        Map<String, Object> body = error(message);
        body.put("errors", errors);
        return body;
    }
}
