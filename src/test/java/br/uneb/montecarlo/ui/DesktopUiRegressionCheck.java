package br.uneb.montecarlo.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.net.ConnectException;
import java.util.List;

import javax.swing.JTable;
import javax.swing.JSplitPane;
import javax.swing.table.TableRowSorter;

import br.uneb.montecarlo.coordinator.JobStatus;

/** Preserves task identity and prevents the output CSV from replacing its input. */
public final class DesktopUiRegressionCheck {
    private DesktopUiRegressionCheck() { }

    public static void main(String[] args) throws Exception {
        ServerTable.Model model = new ServerTable.Model("ID", "Estado");
        model.replace(List.of(new Object[] {"a", "Na fila"},
                new Object[] {"b", "Em execução"}));
        JTable table = new JTable(model);
        table.setRowSelectionInterval(1, 1);
        ServerTable.applyKeepingSelection(table, List.of(new Object[] {"b", "Concluída"},
                new Object[] {"c", "Na fila"}));
        check(model.getRowCount() == 2 && "b".equals(model.getValueAt(0, 0))
                && "c".equals(model.getValueAt(1, 0)), "task list became stale");
        check(table.getSelectedRow() == 0, "selected task was lost");
        ServerTable.applyKeepingSelection(table, List.of());
        check(model.getRowCount() == 0 && table.getSelectedRow() == -1,
                "removed tasks remained visible or selected");
        model.replace(List.of(new Object[] {"x.y", "Na fila"},
                new Object[] {"xyz", "Em execução"}));
        TableRowSorter<ServerTable.Model> sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);
        sorter.setRowFilter(ServerTable.filter("x.y"));
        check(table.getRowCount() == 1 && "x.y".equals(table.getValueAt(0, 0)),
                "search treated a literal dot as a regular expression");
        check("Cancelada".equals(UiStatus.label(JobStatus.CANCELLED)), "cancel label");
        check(UiLayout.clientOrientation(899) == JSplitPane.VERTICAL_SPLIT
                && UiLayout.clientOrientation(900) == JSplitPane.HORIZONTAL_SPLIT,
                "layout changed at the wrong width");
        check(UiErrors.message(new java.util.concurrent.ExecutionException(
                new ConnectException("refused"))).contains("Confira o endereço"),
                "wrapped connection error lost guidance");

        Path source = Files.createTempFile("ui-regression", ".csv");
        try {
            Path alias = source.getParent().resolve(".").resolve(source.getFileName());
            try {
                BatchInput.validatePaths(source, alias);
                throw new AssertionError("same source and destination accepted");
            } catch (IllegalArgumentException expected) { }
        } finally {
            Files.deleteIfExists(source);
        }
        System.out.println("Desktop UI regression checks passed.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
