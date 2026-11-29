package br.uneb.montecarlo;

import java.io.ObjectInputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import br.uneb.montecarlo.client.ProgressClient;
import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.server.ProgressTcpServer;
import br.uneb.montecarlo.simulation.PricingEngine;
import br.uneb.montecarlo.simulation.ProgressListener;

/** Concurrent TCP subscribers, abrupt disconnection and server shutdown. */
public final class NetworkResilienceCheck {
    private static final String HOST = "127.0.0.1";
    private static final OptionParameters INPUT =
            new OptionParameters(100, 100, 0.05, 0.2, 1, 4, 42);

    private NetworkResilienceCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkDisconnectedClient();
        checkServerShutdown();
        System.out.println("Network resilience checks passed.");
    }

    private static void checkDisconnectedClient() throws Exception {
        HoldingEngine engine = new HoldingEngine();
        ExecutorService readers = Executors.newFixedThreadPool(16);
        try (JobCoordinator coordinator = new JobCoordinator(1, 2);
                ProgressTcpServer tcp = new ProgressTcpServer(coordinator, 0, 18)) {
            UUID id = coordinator.submit(INPUT, engine);
            check(engine.entered.await(10, TimeUnit.SECONDS), "job did not start");

            try (Socket invalid = new Socket(HOST, tcp.port())) {
                invalid.getOutputStream().write("WATCH invalid-uuid\n".getBytes(StandardCharsets.US_ASCII));
                invalid.getOutputStream().flush();
            }
            try (Socket disconnected = new Socket(HOST, tcp.port())) {
                disconnected.getOutputStream().write(
                        ("WATCH " + id + "\n").getBytes(StandardCharsets.US_ASCII));
                disconnected.getOutputStream().flush();
                try (ObjectInputStream input = new ObjectInputStream(disconnected.getInputStream())) {
                    JobSnapshot first = (JobSnapshot) input.readObject();
                    check(first.id().equals(id) && first.status() == JobStatus.RUNNING,
                            "disconnected client missed initial snapshot");
                }
            }

            CountDownLatch firstSnapshots = new CountDownLatch(16);
            List<Future<JobSnapshot>> futures = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                futures.add(readers.submit(() -> ProgressClient.watch(
                        HOST, tcp.port(), id, snapshot -> firstSnapshots.countDown())));
            }
            check(firstSnapshots.await(10, TimeUnit.SECONDS),
                    "concurrent TCP subscribers did not receive initial state");
            engine.release.countDown();
            for (Future<JobSnapshot> future : futures) {
                JobSnapshot result = future.get(10, TimeUnit.SECONDS);
                check(result.status() == JobStatus.SUCCEEDED
                        && result.result() != null && result.id().equals(id),
                        "healthy client missed terminal result after another disconnected");
            }
            check(coordinator.await(id, 5, TimeUnit.SECONDS).status() == JobStatus.SUCCEEDED,
                    "client disconnection affected computation");
            check(coordinator.forget(id), "finished job could not be forgotten");
        } finally {
            engine.release.countDown();
            readers.shutdownNow();
        }
    }

    private static void checkServerShutdown() throws Exception {
        HoldingEngine engine = new HoldingEngine();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try (JobCoordinator coordinator = new JobCoordinator(1, 1);
                ProgressTcpServer tcp = new ProgressTcpServer(coordinator, 0, 2)) {
            UUID id = coordinator.submit(INPUT, engine);
            check(engine.entered.await(10, TimeUnit.SECONDS), "shutdown job did not start");
            CountDownLatch firstSnapshot = new CountDownLatch(1);
            Future<JobSnapshot> watcher = reader.submit(() -> ProgressClient.watch(
                    HOST, tcp.port(), id, ignored -> firstSnapshot.countDown()));
            check(firstSnapshot.await(10, TimeUnit.SECONDS),
                    "watcher did not connect before shutdown");
            tcp.close();
            try {
                watcher.get(5, TimeUnit.SECONDS);
                throw new AssertionError("watcher did not observe TCP shutdown");
            } catch (ExecutionException expected) {
                check(expected.getCause() instanceof java.io.IOException,
                        "unexpected failure after TCP shutdown: " + expected.getCause());
            }
            coordinator.close();
            check(coordinator.await(id, 5, TimeUnit.SECONDS).status() == JobStatus.CANCELLED,
                    "coordinator shutdown did not cancel the job");
            check(engine.exited.await(5, TimeUnit.SECONDS),
                    "cancelled worker did not exit");
        } finally {
            engine.release.countDown();
            reader.shutdownNow();
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static final class HoldingEngine implements PricingEngine {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch exited = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        @Override
        public PriceEstimate price(OptionParameters parameters) {
            throw new AssertionError("progress overload expected");
        }

        @Override
        public PriceEstimate price(OptionParameters parameters, ProgressListener listener) {
            entered.countDown();
            try {
                release.await();
                return new PriceEstimate(1, 1, 1, 0, parameters.trajectories());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new CancellationException("worker interrupted");
            } finally {
                exited.countDown();
            }
        }
    }
}
