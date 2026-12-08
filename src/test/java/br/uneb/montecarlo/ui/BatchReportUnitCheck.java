package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Unit checks for one report per CSV run and its aggregate metrics. */
public final class BatchReportUnitCheck {
    private BatchReportUnitCheck() { }

    public static void main(String[] args) throws Exception {
        Path directory = Files.createTempDirectory("batch-report-unit-");
        Path input = directory.resolve("entrada.csv");
        Path output = directory.resolve("entrada-resultados.csv");
        Path report = BatchReport.pathFor(output);
        try {
            Path written = BatchReport.write(input, output,
                    new BatchProcessor.Progress(4, 4, 3, 1, 0, 0),
                    2_000_000_000L, new BigDecimal("5.20"));
            check(written.equals(report), "report path differs from output name");
            List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
            check(lines.size() == 2, "report must have one header and one data row");
            String[] fields = lines.get(1).split(";", -1);
            check(fields.length == 10 && "4".equals(fields[2])
                    && "3".equals(fields[3]) && "1".equals(fields[4])
                    && "0".equals(fields[5]) && "2000,000".equals(fields[6])
                    && "2,000".equals(fields[7]) && "75,00".equals(fields[8])
                    && "5,2".equals(fields[9]), "report metrics are incorrect");
            try {
                BatchReport.write(input, output,
                        new BatchProcessor.Progress(4, 4, 3, 1, 0, 0),
                        2_000_000_000L, new BigDecimal("5.20"));
                throw new AssertionError("existing report was overwritten");
            } catch (FileAlreadyExistsException expected) { }
            try {
                BatchReport.write(input, output,
                        new BatchProcessor.Progress(3, 4, 3, 0, 0, 0),
                        2_000_000_000L, new BigDecimal("5.20"));
                throw new AssertionError("unfinished batch was accepted");
            } catch (IllegalArgumentException expected) { }
        } finally {
            Files.deleteIfExists(report);
            Files.deleteIfExists(directory);
        }
        System.out.println("Batch report unit checks passed.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
