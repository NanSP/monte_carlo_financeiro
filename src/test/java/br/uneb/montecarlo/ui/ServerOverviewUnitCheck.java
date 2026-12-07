package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobDetails;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.PricingEngine;
import br.uneb.montecarlo.simulation.ProgressListener;

/** Checks that the server view contains coherent input and progress snapshots. */
public final class ServerOverviewUnitCheck {
    private ServerOverviewUnitCheck() {
    }

    public static void main(String[] args) throws Exception {
        OptionParameters input = new OptionParameters(120, 110, 0.04, 0.35, 2, 4, 123);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        PricingEngine engine = new PricingEngine() {
            @Override
            public PriceEstimate price(OptionParameters ignored) {
                throw new AssertionError("progress overload expected");
            }

            @Override
            public PriceEstimate price(OptionParameters parameters, ProgressListener listener) {
                listener.onProgress(2, new PriceEstimate(1, 1, 1, 0, 2));
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new CancellationException("interrupted");
                }
                return new PriceEstimate(1, 1, 1, 0, parameters.trajectories());
            }
        };
        try (JobCoordinator coordinator = new JobCoordinator(1, 2)) {
            BigDecimal exchange = new BigDecimal("5.20");
            UUID id = coordinator.submit(input, engine, EngineMode.DYNAMIC, exchange);
            check(entered.await(5, TimeUnit.SECONDS), "job did not publish progress");
            List<JobDetails> running = coordinator.listJobs();
            check(running.size() == 1 && running.get(0).parameters().equals(input)
                    && running.get(0).mode() == EngineMode.DYNAMIC
                    && exchange.equals(running.get(0).brlPerUsd())
                    && running.get(0).snapshot().id().equals(id)
                    && running.get(0).snapshot().status() == JobStatus.RUNNING
                    && running.get(0).snapshot().completedTrajectories() == 2,
                    "server view lost submitted input or progress");
            try {
                running.clear();
                throw new AssertionError("server view was mutable");
            } catch (UnsupportedOperationException expected) {
                // Expected.
            }
            release.countDown();
            check(coordinator.await(id, 5, TimeUnit.SECONDS).status() == JobStatus.SUCCEEDED,
                    "job did not finish");
            check(coordinator.listJobs().get(0).snapshot().status() == JobStatus.SUCCEEDED,
                    "server view missed the result");
            try {
                coordinator.submit(input, engine, EngineMode.DYNAMIC, BigDecimal.ZERO);
                throw new AssertionError("nonpositive rate was accepted");
            } catch (IllegalArgumentException expected) {
                // Invalid currency metadata must not create a job.
            }
            check(coordinator.forget(id) && coordinator.listJobs().isEmpty(),
                    "forgotten job remained visible");
        } finally {
            release.countDown();
        }
        System.out.println("Server overview unit checks passed.");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
