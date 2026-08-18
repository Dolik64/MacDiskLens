package cz.jirkadolezal.macdisklens.model;

public record DiskStats(
        long totalBytes,
        long freeBytes,
        long usedBytes,
        String source
) {
    public static DiskStats unavailable() {
        return new DiskStats(-1, -1, -1, "nedostupné");
    }

    public boolean available() {
        return totalBytes >= 0 && freeBytes >= 0 && usedBytes >= 0;
    }
}
