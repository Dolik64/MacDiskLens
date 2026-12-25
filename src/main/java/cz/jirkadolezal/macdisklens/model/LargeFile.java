package cz.jirkadolezal.macdisklens.model;

import java.nio.file.Path;
import java.time.Instant;

/**
 * @param sizeBytes space actually allocated on disk, the same measure du uses for folders
 */
public record LargeFile(Path path, long sizeBytes, Instant modified) {
    public String displayName() {
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
    }
}
