package cz.jirkadolezal.macdisklens.ui;

import cz.jirkadolezal.macdisklens.model.ScanNode;
import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

public final class FolderTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"Název", "Velikost", "% rodiče", "Stav"};
    private ScanNode parent;
    private List<ScanNode> rows = List.of();

    public void setParentNode(ScanNode parent) {
        this.parent = parent;
        this.rows = parent == null ? List.of() : new ArrayList<>(parent.children());
        fireTableDataChanged();
    }

    public ScanNode nodeAt(int modelRow) {
        return rows.get(modelRow);
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column];
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return switch (columnIndex) {
            case 1 -> Long.class;
            case 2 -> Double.class;
            default -> String.class;
        };
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        ScanNode node = rows.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> node.displayName();
            case 1 -> node.sizeBytes();
            case 2 -> parent == null || parent.sizeBytes() == 0
                    ? 0.0 : (100.0 * node.sizeBytes() / parent.sizeBytes());
            case 3 -> node.incomplete() ? "⚠ neúplné" : node.virtual() ? "soubory" : "OK";
            default -> "";
        };
    }
}
