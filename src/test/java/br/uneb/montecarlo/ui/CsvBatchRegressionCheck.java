package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** RMI/TCP regression for bounded CSV batches, output and cancellation. */
public final class CsvBatchRegressionCheck {
    private CsvBatchRegressionCheck() {
    }

    public static void main(String[] args) throws Exception {
        int rmiPort;
        try (ServerSocket reserve = new ServerSocket(0)) {
            rmiPort = reserve.getLocalPort();
        }
        Path input = Files.createTempFile("monte-carlo-batch-", ".csv");
        Path output = input.resolveSibling(input.getFileName() + "-results.csv");
        Path blockedOutput = input.resolveSibling(input.getFileName() + "-blocked.csv");
        Path blockedReport = BatchReport.pathFor(blockedOutput);
        Path stressInput = Files.createTempFile("monte-carlo-stress-", ".csv");
        Path stressOutput = stressInput.resolveSibling(stressInput.getFileName() + "-results.csv");
        Path forcedInput = Files.createTempFile("monte-carlo-forced-mode-", ".csv");
        Path forcedOutput = forcedInput.resolveSibling(forcedInput.getFileName() + "-results.csv");
        Path cancelInput = Files.createTempFile("monte-carlo-cancel-", ".csv");
        Path cancelOutput = cancelInput.resolveSibling(cancelInput.getFileName() + "-results.csv");
        BigDecimal exchange = new BigDecimal("5.20");
        try (ServerController server = ServerController.start(rmiPort, 0, 0, 3, 4, 2)) {
            StringBuilder csv = new StringBuilder(
                    "S0;K;taxa;volatilidade;prazo;trajetorias;semente;modo\n");
            for (int i = 0; i < 24; i++) {
                csv.append(100 + i).append(";100;0,05;0,2;1;257;")
                        .append(42 + i).append(';')
                        .append(i % 2 == 0 ? "SEQUENTIAL" : "").append('\n');
            }
            csv.append("100;100;0,05;invalido;1;257;9;\n");
            Files.writeString(input, csv, StandardCharsets.UTF_8);
            AtomicInteger snapshots = new AtomicInteger();
            BatchProcessor processor = new BatchProcessor("127.0.0.1", rmiPort,
                    EngineMode.DYNAMIC, 4, exchange, ignored -> { },
                    ignored -> snapshots.incrementAndGet());
            var summary = processor.run(input, output);
            check(summary.progress().total() == 25
                    && summary.progress().finished() == 25
                    && summary.progress().succeeded() == 24
                    && summary.progress().failed() == 1
                    && summary.progress().active() == 0
                    && snapshots.get() > 0, "batch totals or TCP progress");
            List<String> lines = Files.readAllLines(output, StandardCharsets.UTF_8);
            check(lines.size() == 26, "one output row per input row");
            List<String> reportLines = Files.readAllLines(BatchReport.pathFor(output),
                    StandardCharsets.UTF_8);
            String[] reportFields = reportLines.get(1).split(";", -1);
            check(reportLines.size() == 2 && reportFields.length == 10
                    && "25".equals(reportFields[2]) && "24".equals(reportFields[3])
                    && "1".equals(reportFields[4]) && "0".equals(reportFields[5])
                    && "96,00".equals(reportFields[8]),
                    "CSV run did not generate its own report");
            Files.writeString(blockedReport, "relatório anterior", StandardCharsets.UTF_8);
            try {
                new BatchProcessor("127.0.0.1", rmiPort, EngineMode.DYNAMIC, 1,
                        exchange, ignored -> { }).run(input, blockedOutput);
                throw new AssertionError("existing report was overwritten");
            } catch (IllegalArgumentException expected) {
                check(!Files.exists(blockedOutput)
                        && "relatório anterior".equals(Files.readString(blockedReport)),
                        "existing report was not protected before processing");
            }
            SequentialPricingEngine sequential = new SequentialPricingEngine();
            boolean invalidFound = false;
            int successRows = 0;
            Set<String> outputIds = new HashSet<>();
            for (String line : lines.subList(1, lines.size())) {
                String[] fields = line.split(";", -1);
                int sourceLine = Integer.parseInt(fields[0]);
                if (sourceLine == 26) {
                    invalidFound = "INVALID".equals(fields[2])
                            && "5,2".equals(fields[7])
                            && fields[8].isEmpty() && fields[9].isEmpty();
                    continue;
                }
                check("SUCCEEDED".equals(fields[2]) && !fields[1].isEmpty(),
                        "valid row did not succeed");
                outputIds.add(fields[1]);
                int index = sourceLine - 2;
                OptionParameters parameters = new OptionParameters(
                        100 + index, 100, 0.05, 0.2, 1, 257, 42 + index);
                double expected = sequential.price(parameters).price();
                double actual = Double.parseDouble(fields[3].replace(',', '.'));
                check("5,2".equals(fields[7])
                        && MoneyFormatter.brl(expected).equals(fields[8])
                        && MoneyFormatter.usd(expected, exchange).equals(fields[9])
                        && fields[10].startsWith("R$ ")
                        && fields[11].startsWith("USD ")
                        && fields[12].startsWith("R$ ")
                        && fields[13].startsWith("USD "), "formatted currencies missing");
                check(Math.abs(actual - expected) < 1e-10,
                        "batch result differs from sequential reference");
                successRows++;
            }
            check(invalidFound && successRows == 24 && server.jobs().isEmpty(),
                    "invalid row or server cleanup");
            var monitored = server.monitorJobs();
            check(monitored.size() == 24
                    && monitored.stream().allMatch(job ->
                            job.snapshot().status() == JobStatus.SUCCEEDED
                            && exchange.equals(job.brlPerUsd())
                            && outputIds.contains(job.snapshot().id().toString())),
                    "CSV results disappeared from the server monitor after release");
            check(monitored.stream().filter(job -> job.mode() == EngineMode.SEQUENTIAL).count() == 12
                    && monitored.stream().filter(job -> job.mode() == EngineMode.DYNAMIC).count() == 12,
                    "normal CSV import ignored explicit row modes");

            Files.writeString(forcedInput,
                    "S0;K;taxa;volatilidade;prazo;trajetorias;semente;modo\n"
                    + "100;100;0,05;0,2;1;257;42;SEQUENTIAL\n",
                    StandardCharsets.UTF_8);
            new BatchProcessor("127.0.0.1", rmiPort, EngineMode.DYNAMIC, 1,
                    exchange, ignored -> { }, ignored -> { }, EngineMode.OPENCL)
                    .run(forcedInput, forcedOutput);
            String forcedId = Files.readAllLines(forcedOutput, StandardCharsets.UTF_8)
                    .get(1).split(";", -1)[1];
            check(server.monitorJobs().stream().anyMatch(job ->
                    job.snapshot().id().toString().equals(forcedId)
                            && job.mode() == EngineMode.OPENCL),
                    "benchmark did not force OpenCL for a row with an explicit mode");

            try (var large = Files.newBufferedWriter(stressInput, StandardCharsets.UTF_8)) {
                large.write("S0;K;taxa;volatilidade;prazo;trajetorias;semente\n");
                for (int i = 0; i < 10_000; i++) {
                    large.write("100;100;0,05;invalido;1;257;9\n");
                }
            }
            AtomicInteger updates = new AtomicInteger();
            var stressed = new BatchProcessor("127.0.0.1", rmiPort,
                    EngineMode.DYNAMIC, 4, exchange, ignored -> updates.incrementAndGet())
                    .run(stressInput, stressOutput);
            check(stressed.progress().failed() == 10_000
                    && stressed.progress().finished() == 10_000
                    && updates.get() <= 1_005
                    && Files.readAllLines(stressOutput, StandardCharsets.UTF_8).size() == 10_001
                    && server.jobs().isEmpty(), "large CSV streamed incorrectly");
            StringBuilder longCsv = new StringBuilder(
                    "S0;K;taxa;volatilidade;prazo;trajetorias;semente\n");
            for (int i = 0; i < 6; i++) {
                longCsv.append("100;100;0,05;0,2;1;500000000;")
                        .append(i).append('\n');
            }
            Files.writeString(cancelInput, longCsv, StandardCharsets.UTF_8);
            CountDownLatch active = new CountDownLatch(1);
            BatchProcessor cancellable = new BatchProcessor("127.0.0.1", rmiPort,
                    EngineMode.SEQUENTIAL, 1, exchange, progress -> {
                        if (progress.active() > 0) active.countDown();
                    });
            CompletableFuture<BatchProcessor.Summary> running = CompletableFuture.supplyAsync(() -> {
                try {
                    return cancellable.run(cancelInput, cancelOutput);
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            });
            check(active.await(10, TimeUnit.SECONDS), "batch did not start a task");
            cancellable.cancel();
            var cancelled = running.get(20, TimeUnit.SECONDS);
            check(cancelled.progress().finished() == 6
                    && cancelled.progress().cancelled() >= 5
                    && Files.readAllLines(cancelOutput, StandardCharsets.UTF_8).size() == 7
                    && server.jobs().isEmpty(), "batch cancellation lost rows or jobs");
            String[] cancelReport = Files.readAllLines(BatchReport.pathFor(cancelOutput),
                    StandardCharsets.UTF_8).get(1).split(";", -1);
            check("6".equals(cancelReport[2])
                    && Long.parseLong(cancelReport[5]) == cancelled.progress().cancelled(),
                    "cancelled CSV did not retain its own report");
        } finally {
            Files.deleteIfExists(input);
            Files.deleteIfExists(output);
            Files.deleteIfExists(blockedReport);
            Files.deleteIfExists(blockedOutput);
            Files.deleteIfExists(stressInput);
            Files.deleteIfExists(stressOutput);
            Files.deleteIfExists(forcedInput);
            Files.deleteIfExists(forcedOutput);
            Files.deleteIfExists(cancelInput);
            Files.deleteIfExists(cancelOutput);
            Files.deleteIfExists(BatchReport.pathFor(output));
            Files.deleteIfExists(BatchReport.pathFor(stressOutput));
            Files.deleteIfExists(BatchReport.pathFor(forcedOutput));
            Files.deleteIfExists(BatchReport.pathFor(cancelOutput));
        }
        System.out.println("CSV batch regression checks passed.");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
