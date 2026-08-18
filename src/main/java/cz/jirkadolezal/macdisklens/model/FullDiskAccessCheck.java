package cz.jirkadolezal.macdisklens.model;

import java.nio.file.Path;
import java.util.List;

public record FullDiskAccessCheck(
        Status status,
        List<Path> accessiblePaths,
        List<String> failures
) {
    public FullDiskAccessCheck {
        accessiblePaths = List.copyOf(accessiblePaths);
        failures = List.copyOf(failures);
    }

    public boolean granted() {
        return status == Status.GRANTED;
    }

    public enum Status {
        GRANTED,
        DENIED,
        UNVERIFIABLE,
        NOT_MACOS
    }
}