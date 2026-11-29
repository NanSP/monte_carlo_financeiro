package br.uneb.montecarlo;

import java.net.ServerSocket;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.client.ProgressClient;
import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.server.PricingServiceImpl;
import br.uneb.montecarlo.server.ProgressTcpServer;
import br.uneb.montecarlo.simulation.PricingEngine;
import br.uneb.montecarlo.simulation.ProgressListener;

/** Exercises real RMI calls and TCP subscriptions with concurrent clients. */
public final class NetworkCheck {
    private NetworkCheck() {
    }

    public static void main(String[] args) throws Exception {
        int rmiPort;
        try (ServerSocket reserve = new ServerSocket(0)) {
            rmiPort = reserve.getLocalPort();
        }
        ExecutorService callers = Executors.newFixedThreadPool(8);
        try (JobCoordinator coordinator = new JobCoordinator(4, 12);
                ProgressTcpServer tcp = new ProgressTcpServer(coordinator, 0, 12)) {
            PricingServiceImpl service = new PricingServiceImpl(coordinator, tcp.port(), 2, 0);
            Registry registry = LocateRegistry.createRegistry(rmiPort);
            try {
                registry.bind(PricingService.NAME, service);
                PricingService remote = (PricingService) LocateRegistry.getRegistry(
                        "127.0.0.1", rmiPort).lookup(PricingService.NAME);
                check(remote.progressPort() == tcp.port(), "wrong TCP port");

                OptionParameters input = new OptionParameters(100, 100, 0.05, 0.2, 1, 40_000, 42);
                List<Future<JobSnapshot>> futures = new ArrayList<>();
                EngineMode[] cpuModes = {EngineMode.SEQUENTIAL, EngineMode.STATIC, EngineMode.DYNAMIC};
                for (int i = 0; i < 8; i++) {
                    EngineMode mode = cpuModes[i % cpuModes.length];
                    futures.add(callers.submit(() -> {
                        UUID id = remote.submit(input, mode);
                        JobSnapshot last = ProgressClient.watch("127.0.0.1", remote.progressPort(), id,
                                snapshot -> check(snapshot.id().equals(id), "wrong job in stream"));
                        check(last.status() == JobStatus.SUCCEEDED && last.result() != null,
                                "remote job failed");
                        check(last.equals(remote.snapshot(id)), "RMI and TCP snapshots differ");
                        check(remote.forget(id), "could not forget completed job");
                        return last;
                    }));
                }
                for (Future<JobSnapshot> future : futures) {
                    check(future.get(15, TimeUnit.SECONDS).completedTrajectories() == 40_000,
                            "missing trajectories");
                }

                UUID openClId = remote.submit(
                        new OptionParameters(100, 100, 0.05, 0.2, 1, 8_193, 42),
                        EngineMode.OPENCL);
                JobSnapshot openClResult = ProgressClient.watch(
                        "127.0.0.1", tcp.port(), openClId, ignored -> { });
                check(openClResult.status() == JobStatus.SUCCEEDED,
                        "remote OpenCL job failed: " + openClResult.error());
                OpenClUnitCheck.close(new br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine()
                                .price(new OptionParameters(100, 100, 0.05, 0.2, 1, 8_193, 42)),
                        openClResult.result(), 0.0001, "remote OpenCL result");
                check(remote.forget(openClId), "remote OpenCL result not forgotten");

                CountDownLatch progressPublished = new CountDownLatch(1);
                CountDownLatch finish = new CountDownLatch(1);
                PricingEngine paused = new PricingEngine() {
                    public PriceEstimate price(OptionParameters p) {
                        throw new AssertionError("progress overload expected");
                    }

                    public PriceEstimate price(OptionParameters p, ProgressListener listener) {
                        PriceEstimate partial = new PriceEstimate(1, 1, 1, 0, 2);
                        listener.onProgress(2, partial);
                        progressPublished.countDown();
                        try {
                            finish.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new java.util.concurrent.CancellationException();
                        }
                        return new PriceEstimate(1, 1, 1, 0, p.trajectories());
                    }
                };
                UUID pausedId = coordinator.submit(new OptionParameters(100, 100, 0.05, 0.2, 1, 4, 9),
                        paused);
                check(progressPublished.await(3, TimeUnit.SECONDS), "partial progress missing");
                CountDownLatch received = new CountDownLatch(1);
                Future<JobSnapshot> watched = callers.submit(() -> ProgressClient.watch(
                        "127.0.0.1", tcp.port(), pausedId, snapshot -> {
                            if (snapshot.completedTrajectories() == 2) received.countDown();
                        }));
                check(received.await(3, TimeUnit.SECONDS), "TCP client missed partial estimate");
                finish.countDown();
                check(watched.get(3, TimeUnit.SECONDS).status() == JobStatus.SUCCEEDED,
                        "TCP client missed terminal state");

                UUID cancellable = remote.submit(
                        new OptionParameters(100, 100, 0.05, 0.2, 1, 500_000_000, 7),
                        EngineMode.SEQUENTIAL);
                check(remote.cancel(cancellable), "remote cancellation rejected");
                check(ProgressClient.watch("127.0.0.1", tcp.port(), cancellable, ignored -> { })
                        .status() == JobStatus.CANCELLED, "cancelled state not streamed");
                check(remote.forget(cancellable), "cancelled job not forgotten");
            } finally {
                registry.unbind(PricingService.NAME);
                UnicastRemoteObject.unexportObject(service, true);
                UnicastRemoteObject.unexportObject(registry, true);
            }
        } finally {
            callers.shutdownNow();
        }
        System.out.println("Network checks passed.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
