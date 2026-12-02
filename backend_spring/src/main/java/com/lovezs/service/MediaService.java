package com.lovezs.service;

import com.lovezs.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Filesystem layout is shared with nginx and with the Django deployment:
 * <pre>
 * MEDIA_ROOT/<uuid>.<ext>                 original
 * MEDIA_ROOT/thumbnails/<uuid>.webp          Django-generated thumbnail
 * MEDIA_ROOT/compressed/<uuid>.webp          Django-generated detail image
 * </pre>
 *
 * <p>Java has no built-in WebP encoder and the JDK cannot decode HEIC, so derivative
 * generation is delegated to an OPTIONAL external command (cwebp / ImageMagick).
 * Existing Django-generated derivatives are read as-is by Views.thumbnailUrl(),
 * which is what keeps all 167 existing photos rendering identically after the cutover.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService {

    private final AppProperties properties;

    public record Stored(String filename, String path, String url, String compressedUrl) {
    }

    public Path root() {
        return Paths.get(properties.getMedia().getRoot()).toAbsolutePath().normalize();
    }

    public Stored store(MultipartFile file) throws IOException {
        String original = file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename();
        String ext = "";
        int dot = original.lastIndexOf('.');
        if (dot >= 0) {
            ext = original.substring(dot).toLowerCase(Locale.ROOT);
        }
        String filename = UUID.randomUUID().toString().replace("-", "") + ext;
        Path root = root();
        Files.createDirectories(root);
        Path target = root.resolve(filename);
        file.transferTo(target);

        String compressedUrl = "";
        if (isImage(file.getContentType())) {
            compressedUrl = generateDerivatives(root, filename);
        }
        String prefix = properties.getMedia().getUrlPrefix();
        return new Stored(filename, "/" + filename, prefix + filename, compressedUrl);
    }

    private String generateDerivatives(Path root, String filename) {
        String command = properties.getMedia().getConverterCommand();
        if (command == null || command.isBlank()) {
            // Strict Django-compatible fallback: no WebP writer available -> empty
            // compressed_url, thumbnail_url falls back to /media/thumbnails/<filename>.
            return "";
        }
        try {
            String base = filename.contains(".") ? filename.substring(0, filename.lastIndexOf('.')) : filename;
            Path thumbnails = Files.createDirectories(root.resolve("thumbnails"));
            Path compressed = Files.createDirectories(root.resolve("compressed"));
            String input = root.resolve(filename).toString();
            String thumbOut = thumbnails.resolve(base + ".webp").toString();
            String detailOut = compressed.resolve(base + ".webp").toString();
            run(command, input, thumbOut);
            run(command, input, detailOut);
            return properties.getMedia().getUrlPrefix() + "compressed/" + base + ".webp";
        } catch (Exception ex) {
            log.warn("Derivative generation failed for {}, keeping original only", filename, ex);
            return "";
        }
    }

    private void run(String template, String input, String output) throws Exception {
        List<String> parts = new ArrayList<>();
        for (String token : template.trim().split("\\s+")) {
            parts.add(token.replace("{input}", input).replace("{output}", output));
        }
        Process process = new ProcessBuilder(parts)
                .redirectErrorStream(true)
                .start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("converter timeout");
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("converter exited with " + process.exitValue());
        }
    }

    public static boolean isImage(String contentType) {
        return contentType != null && contentType.startsWith("image/");
    }

    public static boolean isAllowed(String contentType) {
        return contentType != null
                && (contentType.startsWith("image/") || contentType.startsWith("video/"));
    }

    public static boolean isHeif(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        return lower.endsWith(".heic") || lower.endsWith(".heif") || lower.endsWith(".hif");
    }
}
