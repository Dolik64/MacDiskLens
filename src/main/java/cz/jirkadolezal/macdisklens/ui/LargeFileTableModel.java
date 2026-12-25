package cz.jirkadolezal.macdisklens.ui;

import cz.jirkadolezal.macdisklens.model.LargeFile;

import javax.swing.table.AbstractTableModel;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

public final class LargeFileTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"Název", "Velikost", "Změněno", "Složka"};
    private List<LargeFile> rows = List.of();

    public void setFiles(List<LargeFile> files) {
        this.rows = List.copyOf(files);
        fireTableDataChanged();
    }

    public LargeFile fileAt(int modelRow) {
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
        return columnIndex == 1 ? Long.class : String.class;
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        LargeFile file = rows.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> file.displayName();
            case 1 -> file.sizeBytes();
            // ISO format, so sorting the column as text is also chronological.
            case 2 -> LocalDate.ofInstant(file.modified(), ZoneId.systemDefault()).toString();
            case 3 -> String.valueOf(file.path().getParent());
            default -> "";
        };
    }
}
