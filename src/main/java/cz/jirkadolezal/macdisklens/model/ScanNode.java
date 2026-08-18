package cz.jirkadolezal.macdisklens.model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class ScanNode {
    private final Path path;
    private final String customName;
    private final boolean virtual;
    private final long sizeBytes;
    private final List<ScanNode> children = new ArrayList<>();
    private ScanNode parent;
    private boolean incomplete;
    private int directIssueCount;

    public ScanNode(Path path, long sizeBytes) {
        this(path, sizeBytes, null, false);
    }

    public ScanNode(Path path, long sizeBytes, String customName, boolean virtual) {
        this.path = path;
        this.sizeBytes = Math.max(0L, sizeBytes);
        this.customName = customName;
        this.virtual = virtual;
    }

    public Path path() {
        return path;
    }

    public long sizeBytes() {
        return sizeBytes;
    }

    public ScanNode parent() {
        return parent;
    }

    public boolean incomplete() {
        return incomplete;
    }

    public int directIssueCount() {
        return directIssueCount;
    }

    public boolean virtual() {
        return virtual;
    }

    public String displayName() {
        if (customName != null) {
            return customName;
        }
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
    }

    public List<ScanNode> children() {
        return Collections.unmodifiableList(children);
    }

    public void addChild(ScanNode child) {
        child.parent = this;
        children.add(child);
    }

    public void markIncompleteHere() {
        directIssueCount++;
        ScanNode current = this;
        while (current != null) {
            current.incomplete = true;
            current = current.parent;
        }
    }

    public void finishTree() {
        List<ScanNode> realChildren = new ArrayList<>(children);
        for (ScanNode child : realChildren) {
            child.finishTree();
        }

        if (!children.isEmpty()) {
            long childBytes = children.stream().mapToLong(ScanNode::sizeBytes).sum();
            long directBytes = Math.max(0L, sizeBytes - childBytes);
            if (directBytes > 0) {
                addChild(new ScanNode(path, directBytes, "(soubory přímo zde)", true));
            }
        }
        children.sort(Comparator.comparingLong(ScanNode::sizeBytes).reversed());
    }

    public List<ScanNode> flattenedRealNodes() {
        List<ScanNode> result = new ArrayList<>();
        appendRealNodes(result);
        return result;
    }

    private void appendRealNodes(List<ScanNode> output) {
        if (!virtual) {
            output.add(this);
        }
        for (ScanNode child : children) {
            child.appendRealNodes(output);
        }
    }

    @Override
    public String toString() {
        return displayName();
    }
}
