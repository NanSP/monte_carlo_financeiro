package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import br.uneb.montecarlo.api.EngineMode;

/** Runs all four service modes on one CSV and checks their saved comparison. */
public final class CsvBatchBenchmarkRegressionCheck {
    private CsvBatchBenchmarkRegressionCheck() { }

    public static void main(String[] args) throws Exception {
        Path input = Files.createTempFile("benchmark-regression-", ".csv");
        Path outputDirectory = Files.createTempDirectory("benchmark-report-");
        try {
            Files.writeString(input, "S0;K;taxa;volatilidade;prazo;trajetorias;semente;modo\n"
                    + "100;100;0,05;0,20;1;128;42;SEQUENTIAL\n"
                    + "120;110;0,04;0,30;2;129;123;STATIC\n"
                    + "90;95;0,03;0,15;0,5;130;321;DYNAMIC\n"
                    + "100;100;0,05;0,20;1;128;99;MODO_DESCONHECIDO\n");
            Path report = CsvBatchBenchmark.run(List.of(input), outputDirectory, 2, 2,
                    new BigDecimal("5.20"));
            List<String> lines = Files.readAllLines(report);
            check(lines.size() == 5, "report does not have one row per mode");
            for (int index = 0; index < EngineMode.values().length; index++) {
                String[] fields = lines.get(index + 1).split(";", -1);
                check(fields.length == 18 && fields[1].equals(EngineMode.values()[index].name())
                        && fields[2].equals("4") && fields[3].equals("3")
                        && fields[4].equals("1") && fields[6].equals("3")
                        && fields[7].equals("1") && fields[8].equals("0")
                        && fields[9].equals("0") && fields[14].equals("75,00")
                        && Double.parseDouble(fields[10].replace(',', '.')) > 0,
                        "mode failed or report metrics are inconsistent: " + lines.get(index + 1));
                check(index == 3 ? fields[16].isEmpty() : !fields[16].isEmpty(),
                        "CPU efficiency was assigned to the wrong mode");
                String outputName = fields[17].substring(1, fields[17].length() - 1);
                Path modeReport = BatchReport.pathFor(Path.of(outputName));
                String[] modeFields = Files.readAllLines(modeReport).get(1).split(";", -1);
                check("4".equals(modeFields[2]) && "3".equals(modeFields[3])
                        && "1".equals(modeFields[4]),
                        "mode did not get its own CSV report");
            }
            try (var files = Files.list(outputDirectory)) {
                check(files.count() == 9, "consolidated or individual report is missing");
            }
        } finally {
            try (var files = Files.list(outputDirectory)) {
                for (Path file : files.toList()) Files.deleteIfExists(file);
            }
            Files.deleteIfExists(outputDirectory);
            Files.deleteIfExists(input);
        }
        System.out.println("CSV benchmark regression checks passed.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
