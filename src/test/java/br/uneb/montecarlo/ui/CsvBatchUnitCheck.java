package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import br.uneb.montecarlo.api.EngineMode;

/** Unit cases for streaming Excel CSV input and row validation. */
public final class CsvBatchUnitCheck {
    private CsvBatchUnitCheck() {
    }

    public static void main(String[] args) throws Exception {
        Path file = Files.createTempFile("monte-carlo-csv-unit-", ".csv");
        try {
            Files.writeString(file, "\uFEFFsep=;\n"
                    + "Preço inicial;Preço de exercício;Taxa;Volatilidade;Prazo;Trajetórias;Semente;Modo\n"
                    + "\"120,5\";110;0,04;0,35;2;8193;123;STATIC\n"
                    + "100;100;0,05;-0,2;1;100;2;DYNAMIC\n"
                    + "100;100;0,05;0,2;1;128;3;\n", StandardCharsets.UTF_8);
            try (CsvBatchReader reader = new CsvBatchReader(file, EngineMode.SEQUENTIAL)) {
                var first = reader.next();
                check(first.valid() && first.line() == 3 && first.mode() == EngineMode.STATIC
                        && first.parameters().initialPrice() == 120.5, "Excel decimal or mode");
                var invalid = reader.next();
                check(!invalid.valid() && invalid.line() == 4 && invalid.error() != null,
                        "invalid row did not produce a row error");
                var last = reader.next();
                check(last.valid() && last.mode() == EngineMode.SEQUENTIAL
                        && reader.next() == null, "default mode or EOF");
            }
            check(CsvBatchReader.count(file, EngineMode.SEQUENTIAL) == 3,
                    "row count includes invalid entries");

            Files.writeString(file, "S0,K,annualRiskFreeRate,annualVolatility,maturityYears,"
                    + "trajectories,seed\n100,100,0.05,0.2,1,128,42\n", StandardCharsets.UTF_8);
            try (CsvBatchReader reader = new CsvBatchReader(file, EngineMode.DYNAMIC)) {
                check(reader.next().valid(), "comma separated CSV was rejected");
            }
            Files.writeString(file, "S0;K;taxa\n100;100;0,05\n", StandardCharsets.UTF_8);
            try {
                new CsvBatchReader(file, EngineMode.DYNAMIC);
                throw new AssertionError("missing columns were accepted");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("Coluna"), "wrong header error");
            }
        } finally {
            Files.deleteIfExists(file);
        }
        check(CsvBatchReader.count(Path.of("examples/parametros-lote.csv"),
                EngineMode.DYNAMIC) == 2, "documented example is invalid");
        for (int size : new int[] {100, 500, 1000, 5000, 10000}) {
            Path example = Path.of("examples/parametros-lote-" + size + ".csv");
            long rows = 0;
            try (CsvBatchReader reader = new CsvBatchReader(example, EngineMode.DYNAMIC)) {
                CsvBatchReader.Row row;
                while ((row = reader.next()) != null) {
                    check(row.valid(), "invalid example row: " + example + ":" + row.line());
                    rows++;
                }
            }
            check(rows == size && CsvBatchReader.count(example, EngineMode.DYNAMIC) == size,
                    "wrong example size: " + example);
        }
        Path withErrors = Path.of("examples/parametros-lote-1000-com-erros.csv");
        int validRows = 0;
        int invalidRows = 0;
        try (CsvBatchReader reader = new CsvBatchReader(withErrors, EngineMode.DYNAMIC)) {
            CsvBatchReader.Row row;
            while ((row = reader.next()) != null) {
                if (row.valid()) validRows++;
                else {
                    check(row.error() != null && !row.error().isBlank(),
                            "invalid example row has no explanation");
                    invalidRows++;
                }
            }
        }
        check(validRows == 980 && invalidRows == 20
                && CsvBatchReader.count(withErrors, EngineMode.DYNAMIC) == 1000,
                "mixed example has wrong number of valid and invalid rows");
        invalid(() -> new BatchProcessor("localhost", 0, EngineMode.DYNAMIC, 4,
                new BigDecimal("5.20"), ignored -> { }));
        invalid(() -> new BatchProcessor("localhost", 1099, EngineMode.DYNAMIC, 0,
                new BigDecimal("5.20"), ignored -> { }));
        System.out.println("CSV batch unit checks passed.");
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
            throw new AssertionError("invalid configuration was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
