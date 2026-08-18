package cz.jirkadolezal.macdisklens;

import cz.jirkadolezal.macdisklens.model.ScanResult;
import cz.jirkadolezal.macdisklens.model.FullDiskAccessCheck;
import cz.jirkadolezal.macdisklens.service.DuScanner;
import cz.jirkadolezal.macdisklens.service.MacSystemService;
import cz.jirkadolezal.macdisklens.ui.FolderTableModel;
import cz.jirkadolezal.macdisklens.ui.TreemapPanel;
import cz.jirkadolezal.macdisklens.util.ReportExporter;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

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