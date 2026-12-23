package cz.jirkadolezal.macdisklens.service;

import cz.jirkadolezal.macdisklens.model.DiskStats;
import cz.jirkadolezal.macdisklens.model.FullDiskAccessCheck;

import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Desktop;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

public final class MacSystemService {
    private static final Duration COMMAND_TIMEOUT = Duration.ofSeconds(20);

    public DiskStats readDiskStats(Path path) {
        try {
            // diskutil rejects ordinary folders, so ask about the device of the volume they are on.
            String device = Files.getFileStore(path).name();
            CommandOutput output = run(List.of("/usr/sbin/diskutil", "info", "-plist", device),
                    COMMAND_TIMEOUT);
            if (output.exitCode() == 0) {
                Map<String, String> values = parsePlistDictionary(output.stdout());
                long total = firstLong(values, "TotalSize", "Size");
                long free = firstLong(values, "APFSContainerFree", "FreeSpace");
                // APFS volumes share free space, so total - free would also count the other volumes.
                long used = firstLong(values, "CapacityInUse");
                if (used < 0 && total >= 0 && free >= 0) {
                    used = total - free;
                }
                if (total >= 0 && free >= 0 && used >= 0) {
                    return new DiskStats(total, free, used, "diskutil");
                }
            }
        } catch (Exception ignored) {
            // Fall through to the Java file-store approximation.
        }

        try {
            var store = Files.getFileStore(path);
            long total = store.getTotalSpace();
            long free = store.getUsableSpace();
            return new DiskStats(total, free, Math.max(0, total - free), "Java FileStore");
        } catch (IOException ignored) {
            return DiskStats.unavailable();
        }
    }

    public String readSnapshotReport() {
        StringBuilder report = new StringBuilder();
        report.append("TIME MACHINE – LOKÁLNÍ SNAPSHOTY\n\n");
        appendCommand(report, List.of("/usr/bin/tmutil", "listlocalsnapshots", "/"));
        report.append("\n\nAPFS SNAPSHOTY\n\n");
        appendCommand(report, List.of("/usr/sbin/diskutil", "apfs", "listSnapshots", "/"));
        return report.toString();
    }

    /**
     * macOS intentionally exposes no public API that tells an app whether its Full Disk Access
     * switch is enabled. The reliable practical check is an actual read of data protected by TCC.
     */
    public FullDiskAccessCheck checkFullDiskAccess() {
        if (!isMac()) {
            return new FullDiskAccessCheck(FullDiskAccessCheck.Status.NOT_MACOS, List.of(),
                    List.of("Kontrolu Full Disk Access lze provést pouze v macOS."));
        }

        Path home = Path.of(System.getProperty("user.home", ""));
        List<Path> protectedDirectories = List.of(
                home.resolve("Library/Safari"),
                home.resolve("Library/Messages"),
                home.resolve("Library/Mail"),
                home.resolve("Library/Application Support/com.apple.TCC")
        );
        List<Path> accessible = new java.util.ArrayList<>();
        List<String> failures = new java.util.ArrayList<>();
        int missing = 0;

        for (Path directory : protectedDirectories) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory)) {
                // Force the filesystem request now; merely constructing a Path proves nothing.
                stream.iterator().hasNext();
                accessible.add(directory);
            } catch (NoSuchFileException exception) {
                missing++;
            } catch (AccessDeniedException exception) {
                failures.add(directory + ": přístup odepřen");
            } catch (FileSystemException exception) {
                String reason = exception.getReason();
                failures.add(directory + ": " + (reason == null ? exception.getMessage() : reason));
            } catch (DirectoryIteratorException exception) {
                Throwable cause = exception.getCause();
                failures.add(directory + ": " + (cause == null ? exception.getMessage() : cause.getMessage()));
            } catch (IOException | SecurityException exception) {
                failures.add(directory + ": " + exception.getMessage());
            }
        }

        if (!failures.isEmpty()) {
            return new FullDiskAccessCheck(FullDiskAccessCheck.Status.DENIED, accessible, failures);
        }
        if (!accessible.isEmpty()) {
            return new FullDiskAccessCheck(FullDiskAccessCheck.Status.GRANTED, accessible, List.of());
        }
        return new FullDiskAccessCheck(FullDiskAccessCheck.Status.UNVERIFIABLE, List.of(),
                List.of("Na tomto účtu nebyla nalezena žádná z " + missing
                        + " kontrolních složek Safari, Zpráv, Mailu nebo TCC."));
    }

    public void openInFinder(Path path) throws IOException {
        if (isMac()) {
            new ProcessBuilder("/usr/bin/open", "-R", path.toString()).start();
        } else if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().open(path.toFile());
        }
    }

    public void openFullDiskAccessSettings() throws IOException {
        if (!isMac()) {
            throw new IOException("Nastavení Full Disk Access je dostupné pouze v macOS.");
        }
        new ProcessBuilder("/usr/bin/open",
                "x-apple.systempreferences:com.apple.preference.security?Privacy_AllFiles").start();
    }

    public boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    private void appendCommand(StringBuilder report, List<String> command) {
        try {
            CommandOutput output = run(command, COMMAND_TIMEOUT);
            if (!output.stdout().isBlank()) {
                report.append(output.stdout().trim());
            }
            if (!output.stderr().isBlank()) {
                report.append("\n\nChyby:\n").append(output.stderr().trim());
            }
            if (output.stdout().isBlank() && output.stderr().isBlank()) {
                report.append("Žádné položky.");
            }
        } catch (Exception exception) {
            report.append("Nelze načíst: ").append(exception.getMessage());
        }
    }

    private CommandOutput run(List<String> command, Duration timeout)
            throws IOException, InterruptedException {
        Path stdout = Files.createTempFile("macdisklens-command-", ".out");
        Path stderr = Files.createTempFile("macdisklens-command-", ".err");
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectOutput(stdout.toFile());
            builder.redirectError(stderr.toFile());
            Process process = builder.start();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new IOException("Příkaz překročil časový limit.");
            }
            return new CommandOutput(
                    process.exitValue(),
                    Files.readString(stdout, StandardCharsets.UTF_8),
                    Files.readString(stderr, StandardCharsets.UTF_8)
            );
        } finally {
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
        }
    }

    private Map<String, String> parsePlistDictionary(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // Apple plists always declare a DOCTYPE; accept it, but never load the external DTD.
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);

        var document = factory.newDocumentBuilder().parse(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))
        );

        NodeList dictionaries = document.getElementsByTagName("dict");
        Map<String, String> values = new HashMap<>();
        if (dictionaries.getLength() == 0) {
            return values;
        }

        NodeList children = dictionaries.item(0).getChildNodes();
        String pendingKey = null;
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (!(child instanceof Element element)) {
                continue;
            }
            if ("key".equals(element.getTagName())) {
                pendingKey = element.getTextContent();
            } else if (pendingKey != null) {
                values.put(pendingKey, element.getTextContent());
                pendingKey = null;
            }
        }
        return values;
    }

    private long firstLong(Map<String, String> values, String... keys) {
        for (String key : keys) {
            try {
                String value = values.get(key);
                if (value != null) {
                    return Long.parseLong(value.trim());
                }
            } catch (NumberFormatException ignored) {
                // Try the next key.
            }
        }
        return -1;
    }

    private record CommandOutput(int exitCode, String stdout, String stderr) {
    }
}