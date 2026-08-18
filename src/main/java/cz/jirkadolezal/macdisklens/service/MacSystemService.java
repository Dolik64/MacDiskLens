package cz.jirkadolezal.macdisklens.service;

import cz.jirkadolezal.macdisklens.model.DiskStats;

import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Desktop;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
            CommandOutput output = run(List.of("/usr/sbin/diskutil", "info", "-plist", path.toString()),
                    COMMAND_TIMEOUT);
            if (output.exitCode() == 0) {
                Map<String, String> values = parsePlistDictionary(output.stdout());
                long total = firstLong(values, "VolumeTotalSpace", "ContainerTotalSpace");
                long free = firstLong(values, "VolumeFreeSpace", "ContainerFreeSpace");
                long used = firstLong(values, "VolumeUsedSpace");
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

    private CommandOutput run(List<String> command, Duration timeout) throws IOException, InterruptedException {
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
            return new CommandOutput(process.exitValue(),
                    Files.readString(stdout, StandardCharsets.UTF_8),
                    Files.readString(stderr, StandardCharsets.UTF_8));
        } finally {
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
        }
    }

    private Map<String, String> parsePlistDictionary(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        var document = factory.newDocumentBuilder().parse(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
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
