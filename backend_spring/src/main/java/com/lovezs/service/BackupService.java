package com.lovezs.service;

import com.lovezs.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
@RequiredArgsConstructor
public class BackupService {

    private final MediaService mediaService;
    private final DiaryCommentRepository commentRepository;
    private final DiaryPhotoRepository diaryPhotoRepository;
    private final DiaryTagRepository diaryTagRepository;
    private final DiaryRepository diaryRepository;
    private final PhotoRepository photoRepository;
    private final AlbumRepository albumRepository;
    private final CountdownRepository countdownRepository;
    private final NotificationRepository notificationRepository;
    private final DiaryFavoriteRepository favoriteRepository;
    private final GameGuessRepository gameGuessRepository;
    private final GameRoomRepository gameRoomRepository;

    public String filename() {
        return "lovezs-media-backup-" + LocalDate.now(ZoneOffset.UTC) + ".zip";
    }

    /** Streams the ZIP so a 600MB media directory never gets buffered in heap. */
    public void writeZip(OutputStream output) throws IOException {
        Path root = mediaService.root();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            if (!Files.exists(root)) {
                return;
            }
            List<Path> files = new ArrayList<>();
            try (var stream = Files.walk(root)) {
                stream.filter(Files::isRegularFile).sorted().forEach(files::add);
            }
            for (Path file : files) {
                String relative = root.relativize(file).toString().replace('\\', '/');
                zip.putNextEntry(new ZipEntry(relative));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }

    /**
     * POST /api/admin/clear/ (admin only). Django deletes a fixed list of tables and
     * wipes MEDIA_ROOT; we additionally clear dependent tables first, otherwise the
     * PostgreSQL foreign keys would reject the delete.
     */
    @Transactional
    public void clearAll() {
        gameGuessRepository.deleteAll();
        gameRoomRepository.deleteAll();
        notificationRepository.deleteAll();
        favoriteRepository.deleteAll();
        commentRepository.deleteAll();
        diaryPhotoRepository.deleteAll();
        diaryTagRepository.deleteAll();
        diaryRepository.deleteAll();
        photoRepository.deleteAll();
        albumRepository.deleteAll();
        countdownRepository.deleteAll();

        Path root = mediaService.root();
        if (Files.exists(root)) {
            try (var paths = Files.walk(root)) {
                paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                        // best effort, matching shutil.rmtree(ignore_errors=True)
                    }
                });
            } catch (IOException ignored) {
                // best effort
            }
        }
        try {
            Files.createDirectories(root);
        } catch (IOException ignored) {
            // best effort
        }
    }
}
