package com.lovezs.service;

import com.lovezs.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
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
 * MEDIA_ROOT/thumbnails/<uuid>.webp          thumbnail (max 960px)
 * MEDIA_ROOT/compressed/<uuid>.webp          detail image (max 3840px)
 * MEDIA_ROOT/thumbs-small/<uuid>.webp        photo wall thumbnail (200px wide)
 * </pre>
 *
 * <p>Java has no built-in WebP encoder and the JDK cannot decode HEIC, so derivative
 * generation is delegated to an OPTIONAL external command (bundled Python Pillow/pillow-heif
 * script, or cwebp / ImageMagick). Existing Django-generated derivatives are read as-is by
 * Views.thumbnailUrl(), which keeps existing photos rendering identically after the cutover.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService {

    private static final int MAX_CAPTURE_BYTES = 4096;
    private static final int MAX_LOG_SNIPPET_CHARS = 500;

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

    public void deleteMediaFiles(String filename) {
        if (filename == null || filename.isBlank()) {
            return;
        }
        if (filename.contains("/") || filename.contains("\\") || filename.contains("..")
                || filename.indexOf('\0') >= 0 || ".".equals(filename)) {
            log.warn("Refusing to delete unsafe media filename: {}", filename);
            return;
        }
        String base = baseName(filename);
        if (base.isBlank() || ".".equals(base) || "..".equals(base)) {
            log.warn("Refusing to delete media filename with invalid base: {}", filename);
            return;
        }
        Path root = root();
        deleteInsideRoot(root, root.resolve(filename));
        deleteInsideRoot(root, root.resolve("compressed").resolve(base + ".webp"));
        deleteInsideRoot(root, root.resolve("thumbnails").resolve(base + ".webp"));
        deleteInsideRoot(root, root.resolve("thumbs-small").resolve(base + ".webp"));
        deleteInsideRoot(root, root.resolve("previews").resolve(base + ".webp"));
        deleteInsideRoot(root, root.resolve("previews").resolve(base + ".jpg"));
    }

    private void deleteInsideRoot(Path root, Path candidate) {
        Path normalized = candidate.toAbsolutePath().normalize();
        if (!normalized.startsWith(root) || normalized.equals(root)) {
            log.warn("Refusing to delete path outside media root: {}", candidate);
            return;
        }
        try {
            if (Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            Files.deleteIfExists(normalized);
        } catch (IOException ex) {
            log.warn("Failed to delete media file {}: {}", normalized, ex.getMessage());
        }
    }

    private String generateDerivatives(Path root, String filename) {
        String command = properties.getMedia().getConverterCommand();
        if (command == null || command.isBlank()) {
            // Strict Django-compatible fallback: no WebP writer available -> empty
            // compressed_url, thumbnail_url falls back to /media/thumbnails/<filename>.
            return "";
        }
        try {
            String base = baseName(filename);
            Path detailOut = root.resolve("compressed").resolve(base + ".webp");
            if (command.contains("{root}") || command.contains("{filename}")) {
                List<String> parts = new ArrayList<>();
                for (String token : command.trim().split("\\s+")) {
                    parts.add(token.replace("{root}", root.toString()).replace("{filename}", filename));
                }
                run(parts);
            } else {
                Path thumbnails = Files.createDirectories(root.resolve("thumbnails"));
                Path compressed = Files.createDirectories(root.resolve("compressed"));
                String input = root.resolve(filename).toString();
                String thumbOut = thumbnails.resolve(base + ".webp").toString();
                String detailOutPath = compressed.resolve(base + ".webp").toString();
                run(buildLegacyCommand(command, input, thumbOut));
                run(buildLegacyCommand(command, input, detailOutPath));
            }
            if (!Files.isRegularFile(detailOut) || Files.size(detailOut) <= 0) {
                log.warn("Derivative converter succeeded for {} but {} is missing or empty", filename, detailOut);
                return "";
            }
            return properties.getMedia().getUrlPrefix() + "compressed/" + base + ".webp";
        } catch (Exception ex) {
            log.warn("Derivative generation failed for {}, keeping original only: {}", filename, ex.getMessage(), ex);
            return "";
        }
    }

    private static List<String> buildLegacyCommand(String template, String input, String output) {
        List<String> parts = new ArrayList<>();
        for (String token : template.trim().split("\\s+")) {
            parts.add(token.replace("{input}", input).replace("{output}", output));
        }
        return parts;
    }

    private void run(List<String> parts) throws Exception {
        Process process = new ProcessBuilder(parts)
                .redirectErrorStream(true)
                .start();
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> drainStream(process.getInputStream(), captured),
                "media-converter-output");
        reader.setDaemon(true);
        reader.start();

        boolean finished = process.waitFor(60, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            reader.join(1000);
            String snippet = outputSnippet(captured);
            throw new IllegalStateException("converter timeout"
                    + (snippet.isEmpty() ? "" : ": " + snippet));
        }
        reader.join(2000);
        int exitCode = process.exitValue();
        if (exitCode != 0) {
            String snippet = outputSnippet(captured);
            throw new IllegalStateException("converter exited with " + exitCode
                    + (snippet.isEmpty() ? "" : ": " + snippet));
        }
    }

    private static void drainStream(InputStream stream, ByteArrayOutputStream captured) {
        try (InputStream in = stream) {
            byte[] buffer = new byte[1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                int remaining = MAX_CAPTURE_BYTES - captured.size();
                if (remaining > 0) {
                    captured.write(buffer, 0, Math.min(read, remaining));
                }
            }
        } catch (IOException ignored) {
            // Process destroyed or pipe closed.
        }
    }

    private static String outputSnippet(ByteArrayOutputStream captured) {
        String text = captured.toString(StandardCharsets.UTF_8).trim().replaceAll("\\s+", " ");
        if (text.length() > MAX_LOG_SNIPPET_CHARS) {
            return text.substring(0, MAX_LOG_SNIPPET_CHARS) + "...";
        }
        return text;
    }

    private static String baseName(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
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
