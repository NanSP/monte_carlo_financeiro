package br.uneb.montecarlo.ui;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.net.ServerSocket;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.simulation.opencl.OpenClPricingEngine;

/** Measures the complete RMI/TCP CSV workflow once per available service mode. */
public final class CsvBatchBenchmark {
    private static final Locale REPORT_LOCALE = Locale.forLanguageTag("pt-BR");
    private static final double OPENCL_TOLERANCE = 0.0001;
    private static final double CPU_TOLERANCE = 1e-10;

    private CsvBatchBenchmark() { }

    record InputStats(long rows, long validRows, long invalidRows, long trajectories) { }

    public record Metrics(double elapsedMs, double msPerRow, double rowsPerSecond,
            double successPercent, double utilizationPercent, double speedup,
            double cpuEfficiencyPercent) { }

    private record Measurement(Path input, Path output, EngineMode mode, InputStats inputStats,
            BatchProcessor.Progress progress, long mismatches, Metrics metrics) { }

    public static void main(String[] args) throws Exception {
        Path report;
        if (args.length >= 6 && "--files".equals(args[0])) {
            List<Path> inputs = new ArrayList<>();
            for (int index = 5; index < args.length; index++) inputs.add(Path.of(args[index]));
            report = run(inputs, Path.of(args[1]), Integer.parseInt(args[2]),
                    Integer.parseInt(args[3]), MoneyFormatter.parseBrlPerUsd(args[4]));
        } else if (args.length == 6) {
            report = run(List.of(Path.of(args[0]), Path.of(args[1])), Path.of(args[2]),
                    Integer.parseInt(args[3]), Integer.parseInt(args[4]),
                    MoneyFormatter.parseBrlPerUsd(args[5]));
        } else {
            throw new IllegalArgumentException("Uso: CsvBatchBenchmark --files "
                    + "<pastaSaida> <simultaneas> <workers> <cotacaoBRLporUSD> <csv1> [csv2 ...]");
        }
        System.out.println("Relatório: " + report.toAbsolutePath());
    }

    public static Path run(List<Path> inputs, Path outputDirectory, int parallelism,
            int engineWorkers, BigDecimal brlPerUsd) throws Exception {
        if (inputs == null || inputs.isEmpty() || outputDirectory == null
                || parallelism < 1 || parallelism > 32 || engineWorkers < 1) {
            throw new IllegalArgumentException("Entradas, paralelismo ou workers inválidos.");
        }
        MoneyFormatter.rateForCsv(brlPerUsd);
        Files.createDirectories(outputDirectory);
        Path report = outputDirectory.resolve("relatorio-modos.csv");
        if (Files.exists(report)) {
            throw new IllegalArgumentException("O relatório já existe. Escolha outra pasta de saída.");
        }
        List<InputStats> stats = new ArrayList<>();
        for (Path input : inputs) stats.add(inspectInput(input));

        // Fail before a large run if this machine has no usable OpenCL device.
        new OpenClPricingEngine().price(new OptionParameters(100, 100, 0.05, 0.2,
                1, 128, 42));

        List<Measurement> measurements = new ArrayList<>();
        try (BufferedWriter reportWriter = Files.newBufferedWriter(report, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                ServerController server = ServerController.start(freePort(), 0, 0,
                    parallelism, Math.max(32, parallelism * 2), engineWorkers)) {
            writeHeader(reportWriter);
            reportWriter.flush();
            for (int inputIndex = 0; inputIndex < inputs.size(); inputIndex++) {
                Path input = inputs.get(inputIndex).toRealPath();
                InputStats inputStats = stats.get(inputIndex);
                Map<Long, Double> reference = null;
                long sequentialNanos = 0;
                for (EngineMode mode : EngineMode.values()) {
                    System.out.println("Iniciando " + input.getFileName() + " em " + mode
                            + " (" + inputStats.rows() + " linhas)...");
                    Path output = outputDirectory.resolve(stem(input) + "-"
                            + mode.name().toLowerCase(Locale.ROOT) + "-resultados.csv");
                    if (Files.exists(output)) {
                        throw new IllegalArgumentException("Arquivo de resultados já existe: " + output);
                    }
                    int activeJobs = mode == EngineMode.SEQUENTIAL ? 1 : parallelism;
                    BatchProcessor processor = new BatchProcessor("127.0.0.1", server.rmiPort(),
                            mode, activeJobs, brlPerUsd, ignored -> { }, ignored -> { }, mode);
                    long started = System.nanoTime();
                    BatchProcessor.Summary summary = processor.run(input, output);
                    long elapsedNanos = Math.max(1, System.nanoTime() - started);
                    if (summary.progress().total() != inputStats.rows()) {
                        throw new IllegalStateException("O lote não processou todas as linhas: " + output);
                    }
                    Map<Long, Double> prices = successfulPrices(output);
                    if (prices.size() != summary.progress().succeeded()) {
                        throw new IllegalStateException("Contagem de resultados inconsistente: " + output);
                    }
                    if (mode == EngineMode.SEQUENTIAL) {
                        reference = prices;
                        sequentialNanos = elapsedNanos;
                    }
                    long mismatches = mode == EngineMode.SEQUENTIAL ? 0
                            : mismatches(reference, prices, mode);
                    Metrics metrics = metrics(mode, summary.progress(), mismatches,
                            elapsedNanos, sequentialNanos, parallelism, engineWorkers);
                    Measurement measurement = new Measurement(input, output, mode, inputStats,
                            summary.progress(), mismatches, metrics);
                    measurements.add(measurement);
                    writeMeasurement(reportWriter, measurement);
                    reportWriter.flush();
                    System.out.printf(REPORT_LOCALE, "Concluído %s em %s: %.3f ms, %.2f%% de aproveitamento%n",
                            input.getFileName(), mode, metrics.elapsedMs(),
                            metrics.utilizationPercent());
                }
            }
        }
        if (measurements.stream().anyMatch(measurement ->
                measurement.progress().succeeded() != measurement.inputStats().validRows()
                        || measurement.progress().failed() != measurement.inputStats().invalidRows()
                        || measurement.progress().cancelled() != 0
                        || measurement.mismatches() != 0)) {
            throw new IllegalStateException("Alguns resultados falharam ou divergiram. Veja " + report);
        }
        return report;
    }

    static InputStats inspectInput(Path input) throws Exception {
        if (input == null || !Files.isRegularFile(input)) {
            throw new IllegalArgumentException("CSV não encontrado: " + input);
        }
        long rows = 0;
        long validRows = 0;
        long invalidRows = 0;
        long trajectories = 0;
        try (CsvBatchReader reader = new CsvBatchReader(input, EngineMode.SEQUENTIAL)) {
            CsvBatchReader.Row row;
            while ((row = reader.next()) != null) {
                rows++;
                if (row.valid()) {
                    validRows++;
                    trajectories = Math.addExact(trajectories, row.parameters().trajectories());
                } else {
                    invalidRows++;
                }
            }
        }
        if (validRows == 0) throw new IllegalArgumentException("CSV de benchmark sem linhas válidas.");
        return new InputStats(rows, validRows, invalidRows, trajectories);
    }

    public static Metrics metrics(EngineMode mode, BatchProcessor.Progress progress,
            long mismatches, long elapsedNanos, long sequentialNanos,
            int parallelism, int engineWorkers) {
        if (mode == null || progress == null || progress.total() <= 0 || elapsedNanos <= 0
                || sequentialNanos <= 0 || parallelism < 1 || engineWorkers < 1
                || progress.succeeded() < 0 || progress.failed() < 0
                || progress.cancelled() < 0 || mismatches < 0
                || mismatches > progress.succeeded()
                || progress.succeeded() + progress.failed() + progress.cancelled()
                        != progress.total()) {
            throw new IllegalArgumentException("Métricas de benchmark inválidas.");
        }
        double elapsedMs = elapsedNanos / 1_000_000.0;
        double speedup = sequentialNanos / (double) elapsedNanos;
        double efficiency = mode == EngineMode.OPENCL ? Double.NaN
                : mode == EngineMode.SEQUENTIAL ? 100.0
                : 100.0 * speedup / ((double) parallelism * engineWorkers);
        return new Metrics(elapsedMs, elapsedMs / progress.total(),
                progress.succeeded() * 1_000_000_000.0 / elapsedNanos,
                100.0 * progress.succeeded() / progress.total(),
                100.0 * (progress.succeeded() - mismatches) / progress.total(),
                speedup, efficiency);
    }

    private static Map<Long, Double> successfulPrices(Path output) throws Exception {
        Map<Long, Double> prices = new HashMap<>();
        try (BufferedReader reader = Files.newBufferedReader(output, StandardCharsets.UTF_8)) {
            reader.readLine();
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split(";", 5);
                if (fields.length < 4) throw new IllegalStateException("Resultado CSV incompleto.");
                if ("SUCCEEDED".equals(fields[2])) {
                    long sourceLine = Long.parseLong(fields[0]);
                    double price = Double.parseDouble(fields[3].replace(',', '.'));
                    if (prices.putIfAbsent(sourceLine, price) != null) {
                        throw new IllegalStateException("Linha duplicada no resultado CSV: " + sourceLine);
                    }
                }
            }
        }
        return prices;
    }

    private static long mismatches(Map<Long, Double> reference, Map<Long, Double> actual,
            EngineMode mode) {
        double tolerance = mode == EngineMode.OPENCL ? OPENCL_TOLERANCE : CPU_TOLERANCE;
        long mismatches = 0;
        for (var entry : actual.entrySet()) {
            Double expected = reference.get(entry.getKey());
            if (expected == null || Math.abs(expected - entry.getValue()) > tolerance) {
                mismatches++;
            }
        }
        return mismatches;
    }

    private static void writeHeader(BufferedWriter writer) throws Exception {
        writer.write("arquivo;modo;linhas;linhasValidas;linhasInvalidas;trajetorias;"
                    + "sucessos;falhas;canceladas;divergencias"
                    + ";tempoTotalMs;tempoPorLinhaMs;vazaoLinhasPorSegundo;taxaSucessoPercentual"
                    + ";aproveitamentoPercentual;speedupVsSequencial;eficienciaCpuNominalPercentual"
                    + ";arquivoResultados");
        writer.newLine();
    }

    private static void writeMeasurement(BufferedWriter writer, Measurement measurement)
            throws Exception {
        Metrics metric = measurement.metrics();
        BatchProcessor.Progress progress = measurement.progress();
        writer.write(csv(measurement.input().getFileName().toString()) + ";"
                        + measurement.mode() + ";" + progress.total() + ";"
                        + measurement.inputStats().validRows() + ";"
                        + measurement.inputStats().invalidRows() + ";"
                        + measurement.inputStats().trajectories() + ";"
                        + progress.succeeded() + ";" + progress.failed() + ";"
                        + progress.cancelled() + ";" + measurement.mismatches() + ";"
                        + number(metric.elapsedMs(), 3) + ";"
                        + number(metric.msPerRow(), 6) + ";"
                        + number(metric.rowsPerSecond(), 3) + ";"
                        + number(metric.successPercent(), 2) + ";"
                        + number(metric.utilizationPercent(), 2) + ";"
                        + number(metric.speedup(), 4) + ";"
                        + (Double.isNaN(metric.cpuEfficiencyPercent()) ? ""
                                : number(metric.cpuEfficiencyPercent(), 2)) + ";"
                        + csv(measurement.output().toAbsolutePath().toString()));
        writer.newLine();
    }

    private static String number(double value, int decimals) {
        return String.format(REPORT_LOCALE, "%." + decimals + "f", value);
    }

    private static String csv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String stem(Path path) {
        String name = path.getFileName().toString();
        return name.replaceFirst("(?i)\\.csv$", "");
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
