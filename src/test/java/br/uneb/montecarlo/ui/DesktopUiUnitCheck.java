package br.uneb.montecarlo.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.table.TableRowSorter;

import br.uneb.montecarlo.coordinator.JobStatus;

/** Direct checks for labels, CSV preflight and incremental table updates. */
public final class DesktopUiUnitCheck {
    private DesktopUiUnitCheck() { }

    public static void main(String[] args) throws Exception {
        check("Em execução".equals(UiStatus.label(JobStatus.RUNNING)), "running label");
        check("Concluída".equals(UiStatus.label(JobStatus.SUCCEEDED)), "success label");
        check(UiLayout.clientOrientation(700) == JSplitPane.VERTICAL_SPLIT
                && UiLayout.clientOrientation(1100) == JSplitPane.HORIZONTAL_SPLIT,
                "client layout breakpoint");
        check(UiErrors.message(new SocketTimeoutException()).contains("não respondeu"),
                "timeout guidance");
        check(UiErrors.message(new java.rmi.NotBoundException()).contains("serviço de simulação"),
                "RMI service guidance");
        Path source = Files.createTempFile("ui-input", ".csv");
        Path output = source.resolveSibling(source.getFileName() + "-resultados.csv");
        try {
            BatchInput.validatePaths(source, output);
            invalid(() -> BatchInput.validatePaths(source, source));
            Files.writeString(output, "existing");
            invalid(() -> BatchInput.validatePaths(source, output));
        } finally {
            Files.deleteIfExists(source);
            Files.deleteIfExists(output);
        }

        ServerTable.Model model = new ServerTable.Model("ID", "Estado");
        model.replace(List.<Object[]>of(new Object[] {"a", "Na fila"}));
        model.replace(List.<Object[]>of(new Object[] {"a", "Em execução"}));
        check(model.getRowCount() == 1 && "Em execução".equals(model.getValueAt(0, 1)),
                "table did not update existing task");
        model.replace(List.of(new Object[] {"a", "Na fila"},
                new Object[] {"b", "Em execução"}));
        JTable table = new JTable(model);
        TableRowSorter<ServerTable.Model> sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);
        sorter.setRowFilter(ServerTable.filter("EXECUÇÃO"));
        check(table.getRowCount() == 1 && "b".equals(table.getValueAt(0, 0)),
                "search did not match state ignoring case");
        ServerTable.Model large = new ServerTable.Model("ID", "Estado");
        AtomicInteger notifications = new AtomicInteger();
        large.addTableModelListener(ignored -> notifications.incrementAndGet());
        List<Object[]> rows = new ArrayList<>();
        for (int index = 0; index < 10_000; index++) {
            rows.add(new Object[] {index, "Concluída"});
        }
        large.replace(rows);
        check(large.getRowCount() == 10_000 && notifications.get() == 1,
                "large monitor refresh emitted too many UI updates");
        large.replace(rows);
        check(notifications.get() == 1, "unchanged monitor data triggered a redraw");
        invalid(() -> large.replace(List.<Object[]>of(new Object[] {"missing state"})));
        System.out.println("Desktop UI unit checks passed.");
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
            throw new AssertionError("invalid path accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
