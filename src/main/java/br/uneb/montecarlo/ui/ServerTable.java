package br.uneb.montecarlo.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import javax.swing.JTable;
import javax.swing.RowFilter;
import javax.swing.table.AbstractTableModel;

/** A snapshot-based table model with one UI event per monitor refresh. */
public final class ServerTable {
    private ServerTable() { }

    public static final class Model extends AbstractTableModel {
        private final String[] columns;
        private List<Object[]> rows = List.of();

        public Model(String... columns) {
            this.columns = columns.clone();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) { return rows.get(row)[column]; }

        private boolean sameRows(List<Object[]> next) {
            if (rows.size() != next.size()) return false;
            for (int row = 0; row < next.size(); row++) {
                if (!Arrays.equals(rows.get(row), next.get(row))) return false;
            }
            return true;
        }

        public void replace(List<Object[]> next) {
            for (Object[] row : next) {
                if (row.length != columns.length) {
                    throw new IllegalArgumentException("Colunas incompatíveis.");
                }
            }
            if (sameRows(next)) return;
            List<Object[]> copy = new ArrayList<>(next.size());
            for (Object[] row : next) copy.add(row.clone());
            rows = List.copyOf(copy);
            fireTableDataChanged();
        }
    }

    public static void applyKeepingSelection(JTable table, List<Object[]> rows) {
        Model model = (Model) table.getModel();
        if (model.sameRows(rows)) return;
        Object selectedId = table.getSelectedRow() < 0 ? null
                : model.getValueAt(table.convertRowIndexToModel(table.getSelectedRow()), 0);
        table.clearSelection();
        model.replace(rows);
        if (selectedId == null) return;
        for (int row = 0; row < model.getRowCount(); row++) {
            if (selectedId.equals(model.getValueAt(row, 0))) {
                int visibleRow = table.convertRowIndexToView(row);
                if (visibleRow >= 0) table.setRowSelectionInterval(visibleRow, visibleRow);
                return;
            }
        }
    }

    public static RowFilter<Model, Integer> filter(String query) {
        if (query == null || query.isBlank()) return null;
        return RowFilter.regexFilter("(?iu)" + Pattern.quote(query.trim()));
    }
}
