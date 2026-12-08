package br.uneb.montecarlo.ui;

import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.rmi.registry.LocateRegistry;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.client.ProgressClient;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.model.PriceEstimate;

/** Bounded, streaming CSV batch client. Each valid row remains an ordinary RMI job. */
public final class BatchProcessor {
    public record Progress(long finished, long total, long succeeded, long failed,
            long cancelled, int active) {
    }

    public record Summary(Path output, Progress progress) {
    }

    private record Outcome(long line, UUID id, String status, PriceEstimate estimate, String error) {
    }

    private final String host;
    private final int rmiPort;
    private final EngineMode defaultMode;
    private final EngineMode benchmarkMode;
    private final int parallelism;
    private final BigDecimal brlPerUsd;
    private final Consumer<Progress> listener;
    private final Consumer<JobSnapshot> snapshotListener;
    private final AtomicLong lastSnapshotAt = new AtomicLong();
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final ConcurrentHashMap<UUID, Boolean> active = new ConcurrentHashMap<>();
    private volatile PricingService service;
    private long lastReported = -1;
    private boolean activeReported;

    public BatchProcessor(String host, int rmiPort, EngineMode defaultMode,
            int parallelism, BigDecimal brlPerUsd, Consumer<Progress> listener) {
        this(host, rmiPort, defaultMode, parallelism, brlPerUsd, listener, ignored -> { });
    }

    public BatchProcessor(String host, int rmiPort, EngineMode defaultMode,
            int parallelism, BigDecimal brlPerUsd, Consumer<Progress> listener,
            Consumer<JobSnapshot> snapshotListener) {
        this(host, rmiPort, defaultMode, parallelism, brlPerUsd, listener,
                snapshotListener, null);
    }

    BatchProcessor(String host, int rmiPort, EngineMode defaultMode,
            int parallelism, BigDecimal brlPerUsd, Consumer<Progress> listener,
            Consumer<JobSnapshot> snapshotListener, EngineMode benchmarkMode) {
        if (host == null || host.isBlank()) throw new IllegalArgumentException("Informe o servidor.");
        if (rmiPort < 1 || rmiPort > 65_535) {
            throw new IllegalArgumentException("Porta RMI inválida.");
        }
        if (parallelism < 1 || parallelism > 32) {
            throw new IllegalArgumentException("Tarefas simultâneas devem estar entre 1 e 32.");
        }
        this.host = host.trim();
        this.rmiPort = rmiPort;
        this.defaultMode = java.util.Objects.requireNonNull(defaultMode, "defaultMode");
        this.benchmarkMode = benchmarkMode;
        this.parallelism = parallelism;
        MoneyFormatter.rateForCsv(brlPerUsd);
        this.brlPerUsd = brlPerUsd;
        this.listener = java.util.Objects.requireNonNull(listener, "listener");
        this.snapshotListener = java.util.Objects.requireNonNull(snapshotListener, "snapshotListener");
    }

    public Summary run(Path input, Path output) throws Exception {
        if (!started.compareAndSet(false, true)) {
            throw new IllegalStateException("Este lote já foi iniciado.");
        }
        Path source = java.util.Objects.requireNonNull(input, "input").toRealPath();
        Path destination = java.util.Objects.requireNonNull(output, "output").toAbsolutePath().normalize();
        if (source.equals(destination)) {
            throw new IllegalArgumentException("Entrada e saída devem ser arquivos diferentes.");
        }
        Path batchReport = BatchReport.pathFor(destination);
        if (source.equals(batchReport) || Files.exists(batchReport)) {
            throw new IllegalArgumentException("O relatório do lote já existe ou coincide com a entrada: "
                    + batchReport);
        }
        long startedNanos = System.nanoTime();
        long total = CsvBatchReader.count(source, defaultMode);
        service = (PricingService) LocateRegistry.getRegistry(host, rmiPort)
                .lookup(PricingService.NAME);
        int progressPort = service.progressPort();
        ExecutorService workers = Executors.newFixedThreadPool(parallelism);
        ExecutorCompletionService<Outcome> completed = new ExecutorCompletionService<>(workers);
        long finished = 0;
        long succeeded = 0;
        long failed = 0;
        long cancelledRows = 0;
        int inFlight = 0;
        try (CsvBatchReader reader = new CsvBatchReader(source, defaultMode);
                BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            writer.write("\uFEFFlinha;idTarefa;estado;preco;limiteInferior95;limiteSuperior95;erro"
                    + ";cotacaoBRLporUSD;precoBRL;precoUSD;limiteInferior95BRL"
                    + ";limiteInferior95USD;limiteSuperior95BRL;limiteSuperior95USD\n");
            report(new Progress(0, total, 0, 0, 0, 0));
            CsvBatchReader.Row row;
            while ((row = reader.next()) != null) {
                while (inFlight >= parallelism) {
                    Outcome outcome = completed.take().get();
                    inFlight--;
                    write(writer, outcome);
                    finished++;
                    if ("SUCCEEDED".equals(outcome.status())) succeeded++;
                    else if ("CANCELLED".equals(outcome.status())) cancelledRows++;
                    else failed++;
                    report(new Progress(finished, total, succeeded, failed,
                            cancelledRows, inFlight));
                }
                if (!row.valid()) {
                    write(writer, new Outcome(row.line(), null, "INVALID", null, row.error()));
                    finished++;
                    failed++;
                } else if (cancelled.get()) {
                    write(writer, new Outcome(row.line(), null, "CANCELLED", null,
                            "Lote cancelado antes do envio."));
                    finished++;
                    cancelledRows++;
                } else {
                    CsvBatchReader.Row task = row;
                    completed.submit(() -> simulate(task, progressPort));
                    inFlight++;
                }
                report(new Progress(finished, total, succeeded, failed,
                        cancelledRows, inFlight));
            }
            while (inFlight > 0) {
                Outcome outcome = completed.take().get();
                inFlight--;
                write(writer, outcome);
                finished++;
                if ("SUCCEEDED".equals(outcome.status())) succeeded++;
                else if ("CANCELLED".equals(outcome.status())) cancelledRows++;
                else failed++;
                report(new Progress(finished, total, succeeded, failed,
                        cancelledRows, inFlight));
            }
            writer.flush();
            Progress finalProgress = new Progress(finished, total, succeeded, failed,
                    cancelledRows, 0);
            BatchReport.write(source, destination, finalProgress,
                    Math.max(1, System.nanoTime() - startedNanos), brlPerUsd);
            return new Summary(destination, finalProgress);
        } finally {
            cancel();
            workers.shutdownNow();
        }
    }

    private void report(Progress progress) {
        long step = Math.max(1, progress.total() / 1_000);
        boolean firstActive = progress.active() > 0 && !activeReported;
        if (firstActive) activeReported = true;
        if (lastReported < 0 || firstActive || progress.finished() == progress.total()
                || progress.finished() - lastReported >= step) {
            lastReported = progress.finished();
            listener.accept(progress);
        }
    }
    public void cancel() {
        cancelled.set(true);
        PricingService remote = service;
        if (remote == null) return;
        for (UUID id : active.keySet()) {
            try {
                remote.cancel(id);
            } catch (Exception ignored) {
                // A failed cancellation still ends as an individual row result.
            }
        }
    }

    private void reportSnapshot(JobSnapshot snapshot) {
        long now = System.nanoTime();
        long previous = lastSnapshotAt.get();
        if ((previous == 0 || now - previous >= 100_000_000L)
                && lastSnapshotAt.compareAndSet(previous, now)) {
            snapshotListener.accept(snapshot);
        }
    }
    private Outcome simulate(CsvBatchReader.Row row, int progressPort) {
        UUID id = null;
        try {
            id = service.submit(row.parameters(),
                    benchmarkMode == null ? row.mode() : benchmarkMode, brlPerUsd);
            active.put(id, Boolean.TRUE);
            if (cancelled.get()) service.cancel(id);
            JobSnapshot snapshot = ProgressClient.watch(host, progressPort, id, this::reportSnapshot);
            return new Outcome(row.line(), id, snapshot.status().name(), snapshot.result(),
                    snapshot.error());
        } catch (Exception failure) {
            if (id != null) {
                try {
                    service.cancel(id);
                } catch (Exception ignored) {
                    // The final error remains in the output CSV.
                }
            }
            return new Outcome(row.line(), id, "FAILED", null,
                    failure.getClass().getSimpleName() + ": " + failure.getMessage());
        } finally {
            if (id != null) {
                active.remove(id);
                try {
                    service.forget(id);
                } catch (Exception ignored) {
                    // The server retains a finished job if its release cannot be confirmed.
                }
            }
        }
    }

    private void write(BufferedWriter writer, Outcome outcome) throws IOException {
        PriceEstimate estimate = outcome.estimate();
        writer.write(Long.toString(outcome.line()));
        writer.write(';');
        writer.write(outcome.id() == null ? "" : outcome.id().toString());
        writer.write(';');
        writer.write(outcome.status());
        writer.write(';');
        writer.write(estimate == null ? "" : decimal(estimate.price()));
        writer.write(';');
        writer.write(estimate == null ? "" : decimal(estimate.lower95()));
        writer.write(';');
        writer.write(estimate == null ? "" : decimal(estimate.upper95()));
        writer.write(';');
        writer.write(quoted(outcome.error()));
        writer.write(';');
        writer.write(MoneyFormatter.rateForCsv(brlPerUsd));
        writer.write(';');
        writer.write(estimate == null ? "" : MoneyFormatter.brl(estimate.price()));
        writer.write(';');
        writer.write(estimate == null ? "" : MoneyFormatter.usd(estimate.price(), brlPerUsd));
        writer.write(';');
        writer.write(estimate == null ? "" : MoneyFormatter.brl(estimate.lower95()));
        writer.write(';');
        writer.write(estimate == null ? "" : MoneyFormatter.usd(estimate.lower95(), brlPerUsd));
        writer.write(';');
        writer.write(estimate == null ? "" : MoneyFormatter.brl(estimate.upper95()));
        writer.write(';');
        writer.write(estimate == null ? "" : MoneyFormatter.usd(estimate.upper95(), brlPerUsd));
        writer.newLine();
    }

    private static String decimal(double value) {
        return Double.toString(value).replace('.', ',');
    }

    private static String quoted(String text) {
        if (text == null) return "";
        return "\"" + text.replace("\"", "\"\"").replace('\r', ' ').replace('\n', ' ') + "\"";
    }
}
