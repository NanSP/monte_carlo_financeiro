package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.net.ServerSocket;
import java.rmi.registry.LocateRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** Headless regression for the same RMI/TCP flow used by both desktop windows. */
public final class DesktopFlowRegressionCheck {
    private DesktopFlowRegressionCheck() {
    }

    public static void main(String[] args) throws Exception {
        int rmiPort;
        try (ServerSocket reserve = new ServerSocket(0)) {
            rmiPort = reserve.getLocalPort();
        }
        try (ServerController server = ServerController.start(rmiPort, 0, 0, 2, 2, 2)) {
            ClientRequest request = ClientRequest.parse("127.0.0.1", Integer.toString(rmiPort),
                    "DYNAMIC", "120", "110", "0.04", "0.35", "2", "8193", "123");
            List<JobSnapshot> updates = new ArrayList<>();
            UUID[] submitted = new UUID[1];
            BigDecimal exchange = new BigDecimal("5.20");
            JobSnapshot finalState = ClientSession.submitAndWatch(request, exchange,
                    id -> submitted[0] = id, updates::add);
            check(submitted[0] != null && !updates.isEmpty()
                    && finalState.id().equals(submitted[0])
                    && finalState.status() == JobStatus.SUCCEEDED
                    && updates.get(updates.size() - 1).equals(finalState),
                    "desktop client missed the terminal TCP snapshot");
            check(finalState.result().equals(
                    new SequentialPricingEngine().price(request.parameters())),
                    "desktop result differs from sequential reference");
            var jobs = server.jobs();
            check(jobs.size() == 1 && jobs.get(0).parameters().equals(request.parameters())
                    && jobs.get(0).mode() == EngineMode.DYNAMIC
                    && exchange.equals(jobs.get(0).brlPerUsd())
                    && jobs.get(0).snapshot().equals(finalState),
                    "server window data differs from submitted RMI task");
            check(MoneyFormatter.both(finalState.result().price(), exchange).contains("USD ")
                    && MoneyFormatter.interval(finalState.result().lower95(),
                            finalState.result().upper95(), exchange).contains("R$ "),
                    "single result missing currency display");
            check(!ClientSession.cancel(request.host(), request.rmiPort(), submitted[0]),
                    "completed job accepted cancellation");
            check(ClientSession.forget(request.host(), request.rmiPort(), submitted[0])
                    && server.jobs().isEmpty(), "desktop client failed to release the result");

            PricingService remote = (PricingService) LocateRegistry
                    .getRegistry(request.host(), rmiPort).lookup(PricingService.NAME);
            try {
                remote.submit(request.parameters(), EngineMode.DYNAMIC, BigDecimal.ZERO);
                throw new AssertionError("RMI accepted a zero exchange rate");
            } catch (IllegalArgumentException expected) {
                // Invalid rate is rejected by the server.
            }
            UUID cancelled = remote.submit(new OptionParameters(
                    100, 100, 0.05, 0.2, 1, 500_000_000, 7), EngineMode.SEQUENTIAL);
            check(ClientSession.cancel(request.host(), request.rmiPort(), cancelled),
                    "desktop cancellation was rejected");
            check(remote.snapshot(cancelled).status() == JobStatus.CANCELLED,
                    "cancelled job remained active");
            check(ClientSession.forget(request.host(), request.rmiPort(), cancelled),
                    "cancelled job could not be forgotten");
        }
        System.out.println("Desktop flow regression checks passed.");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
