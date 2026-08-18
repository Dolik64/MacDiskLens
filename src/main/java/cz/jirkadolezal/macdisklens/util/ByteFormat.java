package cz.jirkadolezal.macdisklens.util;

import java.text.DecimalFormat;

public final class ByteFormat {
    private static final String[] UNITS = {"B", "KB", "MB", "GB", "TB", "PB"};

    private ByteFormat() {
    }

    public static String human(long bytes) {
        if (bytes < 0) {
            return "—";
        }
        double value = bytes;
        int unit = 0;
        while (value >= 1000.0 && unit < UNITS.length - 1) {
            value /= 1000.0;
            unit++;
        }
        DecimalFormat format = value >= 100 || unit == 0
                ? new DecimalFormat("0")
                : value >= 10 ? new DecimalFormat("0.0") : new DecimalFormat("0.00");
        return format.format(value) + " " + UNITS[unit];
    }
}
