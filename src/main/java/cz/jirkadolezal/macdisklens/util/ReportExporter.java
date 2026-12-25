package cz.jirkadolezal.macdisklens.util;

import cz.jirkadolezal.macdisklens.model.LargeFile;
import cz.jirkadolezal.macdisklens.model.ScanNode;
import cz.jirkadolezal.macdisklens.model.ScanResult;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ReportExporter {
    private ReportExporter() {
    }

    public static void exportCsv(ScanResult result, Path destination) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8)) {
            writer.write("path,size_bytes,size_human,incomplete,direct_issue_count\n");
            for (ScanNode node : result.root().flattenedRealNodes()) {
                writer.write(csv(node.path().toString()));
                writer.write(',');
                writer.write(Long.toString(node.sizeBytes()));
                writer.write(',');
                writer.write(csv(ByteFormat.human(node.sizeBytes())));
                writer.write(',');
                writer.write(Boolean.toString(node.incomplete()));
                writer.write(',');
                writer.write(Integer.toString(node.directIssueCount()));
                writer.write('\n');
            }

            writer.write("\npermission_or_scan_issues\n");
            for (String issue : result.issues()) {
                writer.write(csv(issue));
                writer.write('\n');
            }

            writer.write("\nlargest_files\npath,size_bytes,size_human,modified\n");
            for (LargeFile file : result.largeFiles()) {
                writer.write(csv(file.path().toString()));
                writer.write(',');
                writer.write(Long.toString(file.sizeBytes()));
                writer.write(',');
                writer.write(csv(ByteFormat.human(file.sizeBytes())));
                writer.write(',');
                writer.write(file.modified().toString());
                writer.write('\n');
            }
        }
    }

    private static String csv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
