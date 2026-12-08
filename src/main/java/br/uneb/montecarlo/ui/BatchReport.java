package br.uneb.montecarlo.ui;

import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/** A separate summary for one CSV batch execution. */
final class BatchReport {
    private static final Locale LOCALE = Locale.forLanguageTag("pt-BR");

    private BatchReport() { }

    static Path pathFor(Path output) {
        Path destination = output.toAbsolutePath().normalize();
        String name = destination.getFileName().toString();
        String stem = name.replaceFirst("(?i)\\.csv$", "");
        return destination.resolveSibling(stem + "-relatorio.csv");
    }

    static Path write(Path input, Path output, BatchProcessor.Progress progress,
            long elapsedNanos, BigDecimal brlPerUsd) throws IOException {
        if (elapsedNanos <= 0 || progress.total() < 0 || progress.finished() != progress.total()
                || progress.succeeded() + progress.failed() + progress.cancelled()
                        != progress.total()) {
            throw new IllegalArgumentException("Resumo do lote inválido.");
        }
        Path report = pathFor(output);
        double seconds = elapsedNanos / 1_000_000_000.0;
        double success = progress.total() == 0 ? 0
                : 100.0 * progress.succeeded() / progress.total();
        try (BufferedWriter writer = Files.newBufferedWriter(report, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            writer.write("arquivoEntrada;arquivoResultados;linhas;sucessos;falhas;canceladas;"
                    + "tempoTotalMs;vazaoLinhasPorSegundo;taxaSucessoPercentual;cotacaoBRLporUSD");
            writer.newLine();
            writer.write(quoted(input.toAbsolutePath().normalize().toString()) + ";"
                    + quoted(output.toAbsolutePath().normalize().toString()) + ";"
                    + progress.total() + ";" + progress.succeeded() + ";"
                    + progress.failed() + ";" + progress.cancelled() + ";"
                    + number(elapsedNanos / 1_000_000.0, 3) + ";"
                    + number(progress.finished() / seconds, 3) + ";"
                    + number(success, 2) + ";" + MoneyFormatter.rateForCsv(brlPerUsd));
            writer.newLine();
        }
        return report;
    }

    private static String number(double value, int decimals) {
        return String.format(LOCALE, "%." + decimals + "f", value);
    }

    private static String quoted(String text) {
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
