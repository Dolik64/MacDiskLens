package cz.jirkadolezal.macdisklens.service;

import cz.jirkadolezal.macdisklens.model.ScanNode;
import cz.jirkadolezal.macdisklens.model.ScanResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

public final class DuScanner {
    private static final String DU = "/usr/bin/du";
    private static final String OSASCRIPT = "/usr/bin/osascript";
    private final AtomicReference<Process> activeProcess = new AtomicReference<>();

    public ScanResult scan(Path requestedPath, int requestedDepth, boolean administratorMode,
                           BooleanSupplier cancelled) throws IOException, InterruptedException {
        return scan(requestedPath, requestedDepth, administratorMode, cancelled, () -> { });
    }

    /**
     * @param onAuthorized called once, from the scanning thread, when administrator verification
     *                     has succeeded and the disk is being read; never called in normal mode
     */
    public ScanResult scan(Path requestedPath, int requestedDepth, boolean administratorMode,
                           BooleanSupplier cancelled, Runnable onAuthorized)
            throws IOException, InterruptedException {
        Path root = requestedPath.toAbsolutePath().normalize();
        int depth = Math.max(1, Math.min(6, requestedDepth));

        if (!Files.isDirectory(root)) {
            throw new IOException("Cesta není existující složka: " + root);
        }
        if (root.toString().contains("\n") || root.toString().contains("\r")) {
            throw new IOException("Cesta obsahuje nepodporovaný znak nového řádku.");
        }

        Instant started = Instant.now();
        RawScan raw = administratorMode
                ? runAsAdministrator(root, depth, cancelled, onAuthorized)
                : runNormally(root, depth, cancelled);

        return buildResult(root, raw, Duration.between(started, Instant.now()), administratorMode);
    }

    public void cancel() {
        Process process = activeProcess.getAndSet(null);
        if (process != null && process.isAlive()) {
            process.destroy();
            try {
                if (!process.waitFor(800, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private RawScan runNormally(Path root, int depth, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        Path stdout = Files.createTempFile("macdisklens-du-", ".out");
        Path stderr = Files.createTempFile("macdisklens-du-", ".err");
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    DU, "-k", "-x", "-d", Integer.toString(depth), root.toString());
            builder.redirectOutput(stdout.toFile());
            builder.redirectError(stderr.toFile());
            Process process = builder.start();
            activeProcess.set(process);
            int exitCode = waitFor(process, cancelled);
            return new RawScan(Files.readAllLines(stdout), Files.readAllLines(stderr), exitCode);
        } finally {
            activeProcess.set(null);
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
        }
    }

    private RawScan runAsAdministrator(Path root, int depth, BooleanSupplier cancelled,
                                       Runnable onAuthorized)
            throws IOException, InterruptedException {
        Path stdout = Files.createTempFile("macdisklens-admin-du-", ".out");
        Path stderr = Files.createTempFile("macdisklens-admin-du-", ".err");
        Path status = Files.createTempFile("macdisklens-admin-du-", ".status");
        try {
            // The command only starts after authorization, so its first write signals success.
            // The exit code overwrites the marker once du has finished.
            String shellCommand = "/usr/bin/printf started > " + shellQuote(status.toString())
                    + "; " + shellQuote(DU)
                    + " -k -x -d " + depth + " " + shellQuote(root.toString())
                    + " > " + shellQuote(stdout.toString())
                    + " 2> " + shellQuote(stderr.toString())
                    + "; rc=$?; /usr/bin/printf '%s' \"$rc\" > " + shellQuote(status.toString())
                    + "; exit 0";

            String appleScript = "do shell script \"" + escapeAppleScript(shellCommand)
                    + "\" with administrator privileges";
            ProcessBuilder builder = new ProcessBuilder(OSASCRIPT, "-e", appleScript);
            Path authOut = Files.createTempFile("macdisklens-auth-", ".out");
            Path authErr = Files.createTempFile("macdisklens-auth-", ".err");
            try {
                builder.redirectOutput(authOut.toFile());
                builder.redirectError(authErr.toFile());
                Process process = builder.start();
                activeProcess.set(process);
                AtomicBoolean authorized = new AtomicBoolean();
                int authExit = waitFor(process, () -> {
                    if (!authorized.get() && status.toFile().length() > 0) {
                        authorized.set(true);
                        onAuthorized.run();
                    }
                    return cancelled.getAsBoolean();
                });
                if (authExit != 0) {
                    String message = Files.readString(authErr, StandardCharsets.UTF_8).trim();
                    throw new IOException(message.isBlank()
                            ? "Administrátorské ověření bylo zrušeno nebo selhalo."
                            : message);
                }
            } finally {
                Files.deleteIfExists(authOut);
                Files.deleteIfExists(authErr);
            }

            int exitCode = parseExitCode(Files.readString(status, StandardCharsets.UTF_8));
            return new RawScan(Files.readAllLines(stdout), Files.readAllLines(stderr), exitCode);
        } finally {
            activeProcess.set(null);
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
            Files.deleteIfExists(status);
        }
    }

    private int waitFor(Process process, BooleanSupplier cancelled) throws InterruptedException {
        while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
            if (cancelled.getAsBoolean()) {
                process.destroy();
                throw new CancellationException("Skenování bylo zrušeno.");
            }
        }
        return process.exitValue();
    }

    private ScanResult buildResult(Path root, RawScan raw, Duration duration, boolean administratorMode) {
        Map<Path, ScanNode> nodes = new LinkedHashMap<>();
        for (String line : raw.stdout()) {
            ParsedDuLine parsed = parseDuLine(line);
            if (parsed == null) {
                continue;
            }
            nodes.put(parsed.path(), new ScanNode(parsed.path(), parsed.kibibytes() * 1024L));
        }

        ScanNode rootNode = nodes.computeIfAbsent(root, ignored -> new ScanNode(root, 0));
        List<ScanNode> ordered = nodes.values().stream()
                .filter(node -> node != rootNode)
                .sorted(Comparator.comparingInt(node -> node.path().getNameCount()))
                .toList();

        for (ScanNode node : ordered) {
            Path parentPath = node.path().getParent();
            ScanNode parent = null;
            while (parentPath != null && parentPath.startsWith(root)) {
                parent = nodes.get(parentPath);
                if (parent != null) {
                    break;
                }
                parentPath = parentPath.getParent();
            }
            (parent == null ? rootNode : parent).addChild(node);
        }

        List<String> issues = raw.stderr().stream()
                .filter(line -> !line.isBlank())
                .toList();
        for (String issue : issues) {
            Path issuePath = extractIssuePath(issue);
            ScanNode affected = nearestNode(issuePath, root, nodes);
            (affected == null ? rootNode : affected).markIncompleteHere();
        }
        if (raw.exitCode() != 0 && issues.isEmpty()) {
            rootNode.markIncompleteHere();
        }

        rootNode.finishTree();
        return new ScanResult(root, rootNode, issues, duration, administratorMode, raw.exitCode());
    }

    private ScanNode nearestNode(Path path, Path root, Map<Path, ScanNode> nodes) {
        Path current = path;
        while (current != null && current.startsWith(root)) {
            ScanNode node = nodes.get(current);
            if (node != null) {
                return node;
            }
            current = current.getParent();
        }
        return nodes.get(root);
    }

    private ParsedDuLine parseDuLine(String line) {
        int separator = line.indexOf('\t');
        if (separator < 0) {
            separator = firstWhitespace(line);
        }
        if (separator <= 0 || separator >= line.length() - 1) {
            return null;
        }
        try {
            long kibibytes = Long.parseLong(line.substring(0, separator).trim());
            Path path = Path.of(line.substring(separator).trim()).toAbsolutePath().normalize();
            return new ParsedDuLine(kibibytes, path);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private int firstWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private Path extractIssuePath(String issue) {
        String value = issue.startsWith("du: ") ? issue.substring(4) : issue;
        String[] suffixes = {": Operation not permitted", ": Permission denied", ": No such file or directory"};
        for (String suffix : suffixes) {
            if (value.endsWith(suffix)) {
                value = value.substring(0, value.length() - suffix.length());
                break;
            }
        }
        try {
            return Path.of(value).toAbsolutePath().normalize();
        } catch (RuntimeException ignored) {
            return Path.of("/");
        }
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    private String escapeAppleScript(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private int parseExitCode(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private record RawScan(List<String> stdout, List<String> stderr, int exitCode) {
    }

    private record ParsedDuLine(long kibibytes, Path path) {
    }
}
