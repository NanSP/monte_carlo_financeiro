package br.uneb.montecarlo.ui;

import java.nio.file.Files;
import java.nio.file.Path;

import br.uneb.montecarlo.api.EngineMode;

/** Validates workload fixtures and the definitions of report metrics. */
public final class CsvBatchBenchmarkUnitCheck {
    private CsvBatchBenchmarkUnitCheck() { }

    public static void main(String[] args) throws Exception {
        var first = CsvBatchBenchmark.inspectInput(Path.of("examples/parametros-lote-20000.csv"));
        var second = CsvBatchBenchmark.inspectInput(Path.of("examples/parametros-lote-30000.csv"));
        var introductory = CsvBatchBenchmark.inspectInput(Path.of("examples/parametros-lote.csv"));
        check(introductory.rows() == 2 && introductory.validRows() == 2
                && introductory.invalidRows() == 0, "introductory example changed");
        check(first.rows() == 20_000 && first.validRows() == 20_000
                && first.invalidRows() == 0 && first.trajectories() == 102_410_000,
                "20k fixture changed");
        check(second.rows() == 30_000 && second.validRows() == 30_000
                && second.invalidRows() == 0 && second.trajectories() == 153_615_000,
                "30k fixture changed");
        for (int size : new int[] {100, 500, 1000, 5000, 10000}) {
            var stats = CsvBatchBenchmark.inspectInput(
                    Path.of("examples/parametros-lote-" + size + ".csv"));
            check(stats.rows() == size && stats.validRows() == size
                    && stats.invalidRows() == 0,
                    "example size or validation changed: " + size);
        }
        var mixed = CsvBatchBenchmark.inspectInput(
                Path.of("examples/parametros-lote-1000-com-erros.csv"));
        check(mixed.rows() == 1000 && mixed.validRows() == 980
                && mixed.invalidRows() == 20, "mixed example counts changed");

        var progress = new BatchProcessor.Progress(10, 10, 8, 2, 0, 0);
        var cpu = CsvBatchBenchmark.metrics(EngineMode.DYNAMIC, progress, 1,
                2_000_000_000L, 4_000_000_000L, 2, 4);
        check(cpu.elapsedMs() == 2000 && cpu.msPerRow() == 200
                && cpu.rowsPerSecond() == 4 && cpu.successPercent() == 80
                && cpu.utilizationPercent() == 70 && cpu.speedup() == 2
                && cpu.cpuEfficiencyPercent() == 25, "incorrect benchmark metrics");
        var gpu = CsvBatchBenchmark.metrics(EngineMode.OPENCL, progress, 0,
                2_000_000_000L, 4_000_000_000L, 2, 4);
        check(Double.isNaN(gpu.cpuEfficiencyPercent()),
                "OpenCL was assigned an invented CPU efficiency");
        invalid(() -> CsvBatchBenchmark.metrics(EngineMode.STATIC, progress, 0,
                0, 4_000_000_000L, 2, 4));

        Path withMode = Files.createTempFile("benchmark-mode-", ".csv");
        try {
            Files.writeString(withMode, "S0;K;taxa;volatilidade;prazo;trajetorias;semente;modo\n"
                    + "100;100;0,05;0,2;1;128;42;STATIC\n");
            var accepted = CsvBatchBenchmark.inspectInput(withMode);
            check(accepted.rows() == 1 && accepted.validRows() == 1,
                    "benchmark rejected an existing mode column");
            Files.writeString(withMode, "S0;K;taxa;volatilidade;prazo;trajetorias;semente;modo\n"
                    + "100;100;0,05;0,2;1;128;42;MODO_DESCONHECIDO\n");
            invalid(() -> inspect(withMode));
        } finally {
            Files.deleteIfExists(withMode);
        }
        System.out.println("CSV benchmark unit checks passed.");
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
            throw new AssertionError("invalid benchmark input was accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static void inspect(Path input) {
        try {
            CsvBatchBenchmark.inspectInput(input);
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
