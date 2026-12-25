package cz.jirkadolezal.macdisklens;

import cz.jirkadolezal.macdisklens.model.LargeFile;
import cz.jirkadolezal.macdisklens.model.ScanResult;
import cz.jirkadolezal.macdisklens.model.FullDiskAccessCheck;
import cz.jirkadolezal.macdisklens.service.DuScanner;
import cz.jirkadolezal.macdisklens.service.MacSystemService;
import cz.jirkadolezal.macdisklens.ui.FolderTableModel;
import cz.jirkadolezal.macdisklens.ui.LargeFileTableModel;
import cz.jirkadolezal.macdisklens.ui.TreemapPanel;
import cz.jirkadolezal.macdisklens.util.ReportExporter;

import java.awt.image.BufferedImage;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class SmokeTest {
    private SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory(
                "macdisklens-smoke-"
        );

        try {
            Path photos = Files.createDirectories(
                    root.resolve("photos/selected")
            );
            Path video = Files.createDirectories(
                    root.resolve("video")
            );

            Files.write(
                    photos.resolve("image.raw"),
                    new byte[128 * 1024]
            );
            Files.write(
                    video.resolve("clip.mov"),
                    new byte[256 * 1024]
            );
            // Deeper than the scanned depth, with characters that need quoting.
            Path deep = Files.createDirectories(
                    root.resolve("a/b/c/d/e")
            );
            Path biggest = deep.resolve("Můj 'velký' film.mov");
            Path second = video.resolve("second.mov");
            Files.write(biggest, new byte[24_000_000]);
            Files.write(second, new byte[12_000_000]);
            try (var sparse = new RandomAccessFile(
                    video.resolve("sparse.img").toFile(), "rw")) {
                sparse.setLength(500_000_000L);
            }

            ScanResult result = new DuScanner().scan(
                    root,
                    3,
                    false,
                    () -> false
            );

            require(
                    result.root().sizeBytes() > 0,
                    "Root size must be measured."
            );

            require(
                    result.root().children().stream()
                            .anyMatch(node ->
                                    node.displayName()
                                            .equals("photos")),
                    "Photos directory must be present."
            );

            require(
                    result.root().children().stream()
                            .anyMatch(node ->
                                    node.displayName()
                                            .equals("video")),
                    "Video directory must be present."
            );

            require(
                    result.largeFiles().stream()
                            .map(LargeFile::path)
                            .toList()
                            .equals(List.of(biggest, second)),
                    "Large files must be listed from the biggest, "
                            + "without small and sparse files: "
                            + result.largeFiles()
            );

            LargeFileTableModel largeFileModel =
                    new LargeFileTableModel();
            largeFileModel.setFiles(result.largeFiles());

            require(
                    largeFileModel.getRowCount() == 2,
                    "Large file table must contain both files."
            );

            FolderTableModel tableModel =
                    new FolderTableModel();
            tableModel.setParentNode(result.root());

            require(
                    tableModel.getRowCount() >= 2,
                    "Table model must contain scanned directories."
            );

            TreemapPanel treemap = new TreemapPanel();
            treemap.setParentNode(result.root());
            treemap.setSize(800, 420);

            BufferedImage preview = new BufferedImage(
                    800,
                    420,
                    BufferedImage.TYPE_INT_ARGB
            );
            treemap.paint(preview.getGraphics());

            Path report = root.resolve("report.csv");
            ReportExporter.exportCsv(result, report);

            require(
                    Files.size(report) > 0,
                    "CSV report must not be empty."
            );

            require(
                    Files.readString(report)
                            .contains(biggest.toString()),
                    "CSV report must contain the large files."
            );

            if (!System.getProperty("os.name", "")
                    .toLowerCase()
                    .contains("mac")) {
                FullDiskAccessCheck access =
                        new MacSystemService()
                                .checkFullDiskAccess();

                require(
                        access.status()
                                == FullDiskAccessCheck.Status.NOT_MACOS,
                        "Full Disk Access check must report "
                                + "a non-macOS environment."
                );

                require(
                        !access.granted(),
                        "Full Disk Access must not be "
                                + "granted outside macOS."
                );
            }

            System.out.println(
                    "Smoke test OK: "
                            + result.root().sizeBytes()
                            + " bytes"
            );
        } finally {
            deleteRecursively(root);
        }
    }

    private static void require(
            boolean condition,
            String message
    ) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void deleteRecursively(Path root)
            throws Exception {
        if (!Files.exists(root)) {
            return;
        }

        try (var paths = Files.walk(root)) {
            for (Path path : paths
                    .sorted((left, right) ->
                            right.getNameCount()
                                    - left.getNameCount())
                    .toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}