package com.lovezs.service;

import com.lovezs.common.ApiException;
import com.lovezs.common.GlobalExceptionHandler;
import com.lovezs.config.AppProperties;
import com.lovezs.dto.Views;
import com.lovezs.entity.Album;
import com.lovezs.entity.Photo;
import com.lovezs.repository.AlbumRepository;
import com.lovezs.repository.CascadeDeleteDao;
import com.lovezs.repository.PhotoRepository;
import com.lovezs.security.AuthUser;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MediaAndExceptionTest {

    @Test
    void globalExceptionHandlerReturns404ForNoResourceFound() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/wp-login.php");
        NoResourceFoundException ex = new NoResourceFoundException(HttpMethod.GET, "wp-login.php");

        ResponseEntity<Map<String, Object>> response = handler.handleNoResource(ex, request);

        assertNotNull(response);
        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(false, response.getBody().get("success"));
        assertEquals("资源不存在", response.getBody().get("message"));
    }

    @Test
    void globalExceptionHandlerIgnoresClientDisconnectExceptions() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/diaries/");

        assertNull(handler.handleClientAbort(new AsyncRequestNotUsableException("broken pipe"), request));
        assertNull(handler.handleClientAbort(new ClientAbortException("client reset"), request));
    }

    @Test
    void deleteMediaFilesRemovesOriginalAndAllDerivativesOnly(@TempDir Path tempDir) throws Exception {
        AppProperties properties = new AppProperties();
        properties.getMedia().setRoot(tempDir.toString());
        MediaService mediaService = new MediaService(properties);

        String base = "abc123def456";
        String other = "keep999";

        Path original = Files.writeString(tempDir.resolve(base + ".jpg"), "orig");
        Path compressed = writeInSubdir(tempDir, "compressed", base + ".webp", "comp");
        Path thumbnail = writeInSubdir(tempDir, "thumbnails", base + ".webp", "thumb");
        Path smallThumb = writeInSubdir(tempDir, "thumbs-small", base + ".webp", "small");
        Path previewWebp = writeInSubdir(tempDir, "previews", base + ".webp", "prev-w");
        Path previewJpg = writeInSubdir(tempDir, "previews", base + ".jpg", "prev-j");

        Path siblingOriginal = Files.writeString(tempDir.resolve(other + ".jpg"), "keep");
        Path siblingCompressed = writeInSubdir(tempDir, "compressed", other + ".webp", "keep");

        mediaService.deleteMediaFiles(base + ".jpg");

        assertFalse(Files.exists(original));
        assertFalse(Files.exists(compressed));
        assertFalse(Files.exists(thumbnail));
        assertFalse(Files.exists(smallThumb));
        assertFalse(Files.exists(previewWebp));
        assertFalse(Files.exists(previewJpg));

        assertTrue(Files.exists(siblingOriginal));
        assertTrue(Files.exists(siblingCompressed));
    }

    @Test
    void deleteMediaFilesRejectsPathTraversalAndUnsafeNames(@TempDir Path tempDir) throws Exception {
        Path mediaRoot = Files.createDirectories(tempDir.resolve("media"));
        Path outsideFile = Files.writeString(tempDir.resolve("escape.jpg"), "do-not-delete");
        Path nestedFile = writeInSubdir(mediaRoot, "sub", "nested.jpg", "do-not-delete");

        AppProperties properties = new AppProperties();
        properties.getMedia().setRoot(mediaRoot.toString());
        MediaService mediaService = new MediaService(properties);

        mediaService.deleteMediaFiles(null);
        mediaService.deleteMediaFiles("");
        mediaService.deleteMediaFiles("   ");
        mediaService.deleteMediaFiles(".");
        mediaService.deleteMediaFiles("..");
        mediaService.deleteMediaFiles("../escape.jpg");
        mediaService.deleteMediaFiles("..\\escape.jpg");
        mediaService.deleteMediaFiles("sub/nested.jpg");
        mediaService.deleteMediaFiles("a/../escape.jpg");

        assertTrue(Files.exists(outsideFile));
        assertTrue(Files.exists(nestedFile));
    }

    @Test
    void storeRunsSinglePassRootFilenameConverterAndVerifiesCompressedFile(@TempDir Path tempDir) throws Exception {
        Path mediaRoot = Files.createDirectories(tempDir.resolve("media"));
        Path invocationsLog = tempDir.resolve("invocations.log");
        Path converter = tempDir.resolve("fake_convert.sh");
        Files.writeString(converter, """
                #!/bin/sh
                set -e
                ROOT="$1"
                FILE="$2"
                BASE="${FILE%.*}"
                echo "$ROOT|$FILE" >> "__LOG__"
                mkdir -p "$ROOT/compressed" "$ROOT/thumbnails" "$ROOT/thumbs-small"
                printf 'webp-compressed' > "$ROOT/compressed/$BASE.webp"
                printf 'webp-thumb' > "$ROOT/thumbnails/$BASE.webp"
                printf 'webp-small' > "$ROOT/thumbs-small/$BASE.webp"
                """.replace("__LOG__", invocationsLog.toString()), StandardCharsets.UTF_8);

        AppProperties properties = new AppProperties();
        properties.getMedia().setRoot(mediaRoot.toString());
        properties.getMedia().setUrlPrefix("/media/");
        properties.getMedia().setConverterCommand("sh " + converter + " {root} {filename}");
        MediaService mediaService = new MediaService(properties);

        MockMultipartFile file = new MockMultipartFile(
                "photos", "sample.jpg", "image/jpeg", "fake-jpeg-bytes".getBytes(StandardCharsets.UTF_8));
        MediaService.Stored stored = mediaService.store(file);

        String base = stored.filename().substring(0, stored.filename().lastIndexOf('.'));
        assertEquals("/media/compressed/" + base + ".webp", stored.compressedUrl());
        assertTrue(Files.isRegularFile(mediaRoot.resolve("compressed").resolve(base + ".webp")));
        assertTrue(Files.isRegularFile(mediaRoot.resolve("thumbnails").resolve(base + ".webp")));
        assertTrue(Files.isRegularFile(mediaRoot.resolve("thumbs-small").resolve(base + ".webp")));
        List<String> lines = Files.readAllLines(invocationsLog);
        assertEquals(1, lines.size());
        assertEquals(mediaRoot.toAbsolutePath().normalize() + "|" + stored.filename(), lines.get(0));
    }

    @Test
    void storeSupportsLegacyInputOutputTwoPassConverter(@TempDir Path tempDir) throws Exception {
        Path mediaRoot = Files.createDirectories(tempDir.resolve("media"));
        Path invocationsLog = tempDir.resolve("legacy.log");
        Path converter = tempDir.resolve("legacy_convert.sh");
        Files.writeString(converter, """
                #!/bin/sh
                set -e
                echo "$1|$2" >> "__LOG__"
                printf 'legacy-webp' > "$2"
                """.replace("__LOG__", invocationsLog.toString()), StandardCharsets.UTF_8);

        AppProperties properties = new AppProperties();
        properties.getMedia().setRoot(mediaRoot.toString());
        properties.getMedia().setUrlPrefix("/media/");
        properties.getMedia().setConverterCommand("sh " + converter + " {input} {output}");
        MediaService mediaService = new MediaService(properties);

        MockMultipartFile file = new MockMultipartFile(
                "photos", "legacy.png", "image/png", "png-bytes".getBytes(StandardCharsets.UTF_8));
        MediaService.Stored stored = mediaService.store(file);

        String base = stored.filename().substring(0, stored.filename().lastIndexOf('.'));
        assertEquals("/media/compressed/" + base + ".webp", stored.compressedUrl());
        assertTrue(Files.isRegularFile(mediaRoot.resolve("thumbnails").resolve(base + ".webp")));
        assertTrue(Files.isRegularFile(mediaRoot.resolve("compressed").resolve(base + ".webp")));
        assertEquals(2, Files.readAllLines(invocationsLog).size());
    }

    @Test
    void storeReturnsEmptyCompressedUrlWhenConverterFailsOrProducesNoOutput(@TempDir Path tempDir) throws Exception {
        Path mediaRoot = Files.createDirectories(tempDir.resolve("media"));
        Path failConverter = tempDir.resolve("fail_convert.sh");
        Files.writeString(failConverter, """
                #!/bin/sh
                echo "simulated decode error" >&2
                exit 1
                """, StandardCharsets.UTF_8);

        AppProperties properties = new AppProperties();
        properties.getMedia().setRoot(mediaRoot.toString());
        properties.getMedia().setConverterCommand("sh " + failConverter + " {root} {filename}");
        MediaService mediaService = new MediaService(properties);

        MockMultipartFile file = new MockMultipartFile(
                "photos", "bad.heic", "image/heic", "bad-heic".getBytes(StandardCharsets.UTF_8));
        MediaService.Stored stored = mediaService.store(file);

        assertEquals("", stored.compressedUrl());
        assertTrue(Files.isRegularFile(mediaRoot.resolve(stored.filename())));

        Path noopConverter = tempDir.resolve("noop_convert.sh");
        Files.writeString(noopConverter, "#!/bin/sh\nexit 0\n", StandardCharsets.UTF_8);
        properties.getMedia().setConverterCommand("sh " + noopConverter + " {root} {filename}");

        MockMultipartFile file2 = new MockMultipartFile(
                "photos", "noop.jpg", "image/jpeg", "jpeg-bytes".getBytes(StandardCharsets.UTF_8));
        MediaService.Stored stored2 = mediaService.store(file2);
        assertEquals("", stored2.compressedUrl());
    }

    @Test
    void uploadAssignsCreatedByIdForRegularUser() throws Exception {
        PhotoRepository photoRepository = mock(PhotoRepository.class);
        AlbumRepository albumRepository = mock(AlbumRepository.class);
        MediaService mediaService = mock(MediaService.class);
        Views views = mock(Views.class);
        CascadeDeleteDao cascadeDeleteDao = mock(CascadeDeleteDao.class);

        Album defaultAlbum = new Album();
        defaultAlbum.setId(1L);
        when(albumRepository.findFirstByIsDefaultTrue()).thenReturn(Optional.of(defaultAlbum));
        when(mediaService.store(any())).thenReturn(new MediaService.Stored(
                "photo1.jpg", "/photo1.jpg", "/media/photo1.jpg", "/media/compressed/photo1.webp"));
        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> inv.getArgument(0));
        when(views.photo(any(Photo.class), eq(true))).thenReturn(Map.of("filename", "photo1.jpg"));

        PhotoService photoService = new PhotoService(
                photoRepository, albumRepository, mediaService, new AppProperties(), views, cascadeDeleteDao);

        AuthUser regularUser = new AuthUser(42, "alice", "alice@example.com", false, true, false);
        MultipartFile[] files = {
                new MockMultipartFile("photos", "cat.jpg", "image/jpeg", new byte[]{1, 2, 3})
        };

        photoService.upload(files, regularUser);

        ArgumentCaptor<Photo> captor = ArgumentCaptor.forClass(Photo.class);
        verify(photoRepository).save(captor.capture());
        assertEquals(42, captor.getValue().getCreatedById());
    }

    @Test
    void uploadHeicFailureCleansUpMediaFilesAndUsesSpringErrorMessage() throws Exception {
        PhotoRepository photoRepository = mock(PhotoRepository.class);
        AlbumRepository albumRepository = mock(AlbumRepository.class);
        MediaService mediaService = mock(MediaService.class);
        Views views = mock(Views.class);
        CascadeDeleteDao cascadeDeleteDao = mock(CascadeDeleteDao.class);

        Album defaultAlbum = new Album();
        defaultAlbum.setId(1L);
        when(albumRepository.findFirstByIsDefaultTrue()).thenReturn(Optional.of(defaultAlbum));
        when(mediaService.store(any())).thenReturn(new MediaService.Stored(
                "broken.heic", "/broken.heic", "/media/broken.heic", ""));

        PhotoService photoService = new PhotoService(
                photoRepository, albumRepository, mediaService, new AppProperties(), views, cascadeDeleteDao);

        MultipartFile[] files = {
                new MockMultipartFile("photos", "iphone.heic", "image/heic", new byte[]{1, 2, 3})
        };

        ApiException ex = assertThrows(ApiException.class, () -> photoService.upload(files, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertFalse(ex.getMessage().contains("pillow-heif"));
        verify(mediaService).deleteMediaFiles("broken.heic");
        verify(photoRepository, never()).save(any());
    }

    @Test
    void deleteRemovesPhysicalFilesOnlyAfterCommit() {
        PhotoRepository photoRepository = mock(PhotoRepository.class);
        AlbumRepository albumRepository = mock(AlbumRepository.class);
        MediaService mediaService = mock(MediaService.class);
        Views views = mock(Views.class);
        CascadeDeleteDao cascadeDeleteDao = mock(CascadeDeleteDao.class);

        Photo photo = new Photo();
        photo.setId(7L);
        photo.setFilename("owned.jpg");
        photo.setCreatedById(42);
        when(photoRepository.findById(7L)).thenReturn(Optional.of(photo));

        PhotoService photoService = new PhotoService(
                photoRepository, albumRepository, mediaService, new AppProperties(), views, cascadeDeleteDao);
        AuthUser owner = new AuthUser(42, "alice", "alice@example.com", false, true, false);

        TransactionSynchronizationManager.initSynchronization();
        try {
            photoService.delete(7L, owner);

            verify(cascadeDeleteDao).deletePhotoDependents(7L);
            verify(photoRepository).delete(photo);
            verify(mediaService, never()).deleteMediaFiles(any());

            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(mediaService).deleteMediaFiles("owned.jpg");
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void deleteSkipsFileCleanupWhenTransactionRollsBack() {
        PhotoRepository photoRepository = mock(PhotoRepository.class);
        AlbumRepository albumRepository = mock(AlbumRepository.class);
        MediaService mediaService = mock(MediaService.class);
        Views views = mock(Views.class);
        CascadeDeleteDao cascadeDeleteDao = mock(CascadeDeleteDao.class);

        Photo photo = new Photo();
        photo.setId(8L);
        photo.setFilename("rollback.jpg");
        photo.setCreatedById(42);
        when(photoRepository.findById(8L)).thenReturn(Optional.of(photo));

        PhotoService photoService = new PhotoService(
                photoRepository, albumRepository, mediaService, new AppProperties(), views, cascadeDeleteDao);
        AuthUser owner = new AuthUser(42, "alice", "alice@example.com", false, true, false);

        TransactionSynchronizationManager.initSynchronization();
        try {
            photoService.delete(8L, owner);
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            verify(mediaService, never()).deleteMediaFiles(any());
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void deleteRemovesPhysicalFilesDirectlyWithoutActiveTransaction() {
        PhotoRepository photoRepository = mock(PhotoRepository.class);
        AlbumRepository albumRepository = mock(AlbumRepository.class);
        MediaService mediaService = mock(MediaService.class);
        Views views = mock(Views.class);
        CascadeDeleteDao cascadeDeleteDao = mock(CascadeDeleteDao.class);

        Photo photo = new Photo();
        photo.setId(9L);
        photo.setFilename("direct.jpg");
        photo.setCreatedById(42);
        when(photoRepository.findById(9L)).thenReturn(Optional.of(photo));

        PhotoService photoService = new PhotoService(
                photoRepository, albumRepository, mediaService, new AppProperties(), views, cascadeDeleteDao);
        AuthUser owner = new AuthUser(42, "alice", "alice@example.com", false, true, false);

        photoService.delete(9L, owner);

        verify(mediaService).deleteMediaFiles("direct.jpg");
    }

    private static Path writeInSubdir(Path root, String subdir, String name, String content) throws Exception {
        Path dir = Files.createDirectories(root.resolve(subdir));
        return Files.writeString(dir.resolve(name), content);
    }
}
