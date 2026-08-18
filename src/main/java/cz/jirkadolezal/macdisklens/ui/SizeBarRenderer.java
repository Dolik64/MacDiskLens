package cz.jirkadolezal.macdisklens.ui;

import javax.swing.JProgressBar;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;
import java.awt.Component;

public final class SizeBarRenderer extends JProgressBar implements TableCellRenderer {
    public SizeBarRenderer() {
        super(0, 1000);
        setStringPainted(true);
        setBorderPainted(false);
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        double percent = value instanceof Number number ? number.doubleValue() : 0.0;
        setValue((int) Math.round(Math.max(0, Math.min(100, percent)) * 10));
        setString(String.format("%.1f %%", percent));
        if (isSelected) {
            setForeground(table.getSelectionForeground());
            setBackground(table.getSelectionBackground());
        } else {
            setForeground(table.getForeground());
            setBackground(table.getBackground());
        }
        return this;
    }
}
