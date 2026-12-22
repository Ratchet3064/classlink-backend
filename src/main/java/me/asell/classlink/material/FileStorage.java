package me.asell.classlink.material;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Keeps uploaded files on disk: APP_UPLOAD_DIR/<institute id>/<key>. The key is a random UUID we
 * create, never a name the user typed, so nobody can write outside this folder or guess a file.
 * All file access goes through this class.
 */
@Component
public class FileStorage {

    private final Path root;

    public FileStorage(@Value("${app.upload-dir}") String uploadDir) {
        this.root = Path.of(uploadDir).toAbsolutePath().normalize();
    }

    public void save(Long instituteId, String key, InputStream content) {
        Path file = path(instituteId, key);
        try (content) {
            Files.createDirectories(file.getParent());
            Files.copy(content, file);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save the file", e);
        }
    }

    public Resource open(Long instituteId, String key) {
        return new FileSystemResource(path(instituteId, key));
    }

    public void delete(Long instituteId, String key) {
        try {
            Files.deleteIfExists(path(instituteId, key));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete the file", e);
        }
    }

    /** Package-private for tests: where a file is stored. */
    Path path(Long instituteId, String key) {
        return root.resolve(instituteId.toString()).resolve(key);
    }
}
