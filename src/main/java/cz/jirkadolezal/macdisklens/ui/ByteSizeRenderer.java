package cz.jirkadolezal.macdisklens.ui;

import cz.jirkadolezal.macdisklens.util.ByteFormat;

import javax.swing.JTable;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;

public final class ByteSizeRenderer extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        Object displayValue = value instanceof Number number
                ? ByteFormat.human(number.longValue()) : value;
        return super.getTableCellRendererComponent(table, displayValue, isSelected, hasFocus, row, column);
    }
}
