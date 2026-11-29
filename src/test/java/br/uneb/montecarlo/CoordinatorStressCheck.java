package br.uneb.montecarlo;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.PricingEngine;
import br.uneb.montecarlo.simulation.ProgressListener;

/** Load and shutdown checks with controlled, non-polling worker execution. */
public final class CoordinatorStressCheck {
    private static final OptionParameters INPUT =
            new OptionParameters(100, 100, 0.05, 0.2, 1, 4, 42);

    private CoordinatorStressCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkBoundedLoad();
        checkShutdown();
        System.out.println("Coordinator stress checks passed.");
    }

    private static void checkBoundedLoad() throws Exception {
        HoldingEngine engine = new HoldingEngine(4);
        ExecutorService callers = Executors.newFixedThreadPool(48);
        try (JobCoordinator coordinator = new JobCoordinator(4, 12)) {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<UUID>> calls = new ArrayList<>();
            for (int i = 0; i < 48; i++) {
                calls.add(callers.submit(() -> {
                    start.await();
                    return coordinator.submit(INPUT, engine);
                }));
            }
            start.countDown();
            List<UUID> accepted = new ArrayList<>();
            int rejected = 0;
            for (Future<UUID> call : calls) {
                try {
                    accepted.add(call.get(10, TimeUnit.SECONDS));
                } catch (ExecutionException failure) {
                    if (!(failure.getCause() instanceof RejectedExecutionException)) throw failure;
                    rejected++;
                }
            }
            check(accepted.size() == 16 && rejected == 32,
                    "48 concurrent submissions exceeded four workers and twelve queued jobs");
            check(engine.entered.await(10, TimeUnit.SECONDS), "workers did not start");
            List<UUID> queued = new ArrayList<>();
            for (UUID id : accepted) {
                if (coordinator.snapshot(id).status() == JobStatus.QUEUED) queued.add(id);
            }
            check(queued.size() == 12, "queue size changed while workers were held");

            List<UUID> cancelled = queued.subList(0, 6);
            for (UUID id : cancelled) {
                check(coordinator.cancel(id), "queued cancellation failed");
                check(coordinator.await(id, 5, TimeUnit.SECONDS).status() == JobStatus.CANCELLED,
                        "cancelled queued job ran");
            }
            List<UUID> replacements = new ArrayList<>();
            for (int i = 0; i < 6; i++) replacements.add(coordinator.submit(INPUT, engine));
            engine.release.countDown();
            for (UUID id : accepted) {
                JobStatus expected = cancelled.contains(id) ? JobStatus.CANCELLED : JobStatus.SUCCEEDED;
                check(coordinator.await(id, 10, TimeUnit.SECONDS).status() == expected,
                        "accepted job reached wrong final state");
            }
            for (UUID id : replacements) {
                check(coordinator.await(id, 10, TimeUnit.SECONDS).status() == JobStatus.SUCCEEDED,
                        "replacement job did not use released queue capacity");
            }
            check(engine.maximum.get() <= 4, "concurrent execution exceeded limit");
            for (UUID id : accepted) {
                check(coordinator.forget(id), "terminal job could not be forgotten");
                expectMissing(coordinator, id);
            }
            for (UUID id : replacements) {
                check(coordinator.forget(id), "replacement job could not be forgotten");
                expectMissing(coordinator, id);
            }
        } finally {
            engine.release.countDown();
            callers.shutdownNow();
        }
    }

    private static void checkShutdown() throws Exception {
        HoldingEngine engine = new HoldingEngine(2);
        JobCoordinator coordinator = new JobCoordinator(2, 3);
        List<UUID> ids = new ArrayList<>();
        try {
            for (int i = 0; i < 5; i++) ids.add(coordinator.submit(INPUT, engine));
            check(engine.entered.await(10, TimeUnit.SECONDS), "shutdown workers did not start");
            coordinator.close();
            coordinator.close();
            for (UUID id : ids) {
                check(coordinator.await(id, 5, TimeUnit.SECONDS).status() == JobStatus.CANCELLED,
                        "shutdown left a live job");
            }
            check(engine.exited.await(5, TimeUnit.SECONDS),
                    "running workers did not stop after interruption");
            try {
                coordinator.submit(INPUT, engine);
                throw new AssertionError("closed coordinator accepted a new job");
            } catch (IllegalStateException expected) {
                // Expected.
            }
        } finally {
            coordinator.close();
            engine.release.countDown();
        }
    }

    private static void expectMissing(JobCoordinator coordinator, UUID id) {
        try {
            coordinator.snapshot(id);
            throw new AssertionError("forgotten job remains visible");
        } catch (NoSuchElementException expected) {
            // Expected.
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static final class HoldingEngine implements PricingEngine {
        final CountDownLatch entered;
        final CountDownLatch exited;
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger maximum = new AtomicInteger();

        HoldingEngine(int concurrentWorkers) {
            entered = new CountDownLatch(concurrentWorkers);
            exited = new CountDownLatch(concurrentWorkers);
        }

        @Override
        public PriceEstimate price(OptionParameters parameters) {
            throw new AssertionError("progress overload expected");
        }

        @Override
        public PriceEstimate price(OptionParameters parameters, ProgressListener listener) {
            int count = active.incrementAndGet();
            maximum.accumulateAndGet(count, Math::max);
            entered.countDown();
            try {
                release.await();
                return new PriceEstimate(1, 1, 1, 0, parameters.trajectories());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new CancellationException("worker interrupted");
            } finally {
                active.decrementAndGet();
                exited.countDown();
            }
        }
    }
}
