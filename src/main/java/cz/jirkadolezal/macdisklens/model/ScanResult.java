package cz.jirkadolezal.macdisklens.model;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

public record ScanResult(
        Path requestedPath,
        ScanNode root,
        List<String> issues,
        Duration duration,
        boolean administratorMode,
        int exitCode,
        List<LargeFile> largeFiles
) {
    public ScanResult {
        issues = List.copyOf(issues);
        largeFiles = List.copyOf(largeFiles);
    }

    public boolean complete() {
        return issues.isEmpty() && exitCode == 0 && !root.incomplete();
    }
}
