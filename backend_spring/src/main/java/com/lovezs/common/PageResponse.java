package com.lovezs.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reproduces DRF PageNumberPagination.get_paginated_response().
 *
 * <p>Critical detail: {@code results} is an OBJECT (e.g. {"diaries": [...]}) and NOT an array,
 * because every list view passes a dict to get_paginated_response(). The Vue client relies on this.
 *
 * <pre>
 * {"count": 42, "next": "https://lovezs.me/api/diaries/?page=2", "previous": null,
 *  "results": {"diaries": [...]}}
 * </pre>
 */
public final class PageResponse {

    private PageResponse() {
    }

    public static Map<String, Object> of(long count, int page, int pageSize,
                                         Map<String, Object> results,
                                         HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("count", count);
        body.put("next", link(page + 1, pageSize, count, request));
        body.put("previous", page <= 1 ? null : link(page - 1, pageSize, count, request));
        body.put("results", results);
        return body;
    }

    private static String link(int targetPage, int pageSize, long count, HttpServletRequest request) {
        long pages = (count + pageSize - 1) / pageSize;
        if (targetPage < 1 || targetPage > pages) {
            return null;
        }
        // ForwardedHeaderFilter (server.forward-headers-strategy=framework) makes
        // fromCurrentRequest() honour X-Forwarded-Proto / X-Forwarded-Host from nginx.
        UriComponentsBuilder builder = ServletUriComponentsBuilder.fromCurrentRequest();
        builder.replaceQueryParam("page", targetPage);
        // Preserve the caller's page_size / limit exactly as DRF does.
        return builder.build().toUriString();
    }
}
