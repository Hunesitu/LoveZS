package com.lovezs.controller;

import com.lovezs.common.ApiException;
import com.lovezs.common.ApiResponse;
import com.lovezs.config.AppProperties;
import com.lovezs.security.AuthUser;
import com.lovezs.service.BackupService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class MiscController {

    private final BackupService backupService;
    private final AppProperties properties;

    /**
     * GET /api/health/ — plain JsonResponse in Django, NOT the {success:...} envelope.
     * nginx healthcheck hits this every 30s, so the exact shape matters.
     */
    @GetMapping("/api/health/")
    @ResponseBody
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("timestamp", OffsetDateTime.now(ZoneOffset.UTC)
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        body.put("service", "LoveZs API");
        return body;
    }

    /** GET /api/backup/export/ — streams the ZIP instead of buffering 600MB in memory. */
    @GetMapping("/api/backup/export/")
    public ResponseEntity<StreamingResponseBody> exportBackup() {
        if (properties.getCompat().isBackupExportRequiresAuth()) {
            AuthUser user = AuthUser.require();
            if (!user.isStaff()) {
                throw ApiException.forbidden("仅管理员可导出备份");
            }
        }
        StreamingResponseBody stream = output -> backupService.writeZip(output);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + backupService.filename() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(stream);
    }

    /** POST /api/admin/clear/ — IsAdminUser in Django. */
    @PostMapping("/api/admin/clear/")
    @ResponseBody
    public Map<String, Object> clearAll() {
        AuthUser user = AuthUser.require();
        if (!user.isStaff()) {
            throw ApiException.forbidden("仅管理员可清除数据");
        }
        backupService.clearAll();
        return ApiResponse.success("数据已清除");
    }
}
