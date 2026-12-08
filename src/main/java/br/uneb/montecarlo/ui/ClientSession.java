package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.rmi.registry.LocateRegistry;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.client.ProgressClient;
import br.uneb.montecarlo.coordinator.JobSnapshot;

/** Network operations shared by the client window and headless checks. */
public final class ClientSession {
    private ClientSession() {
    }

    public static JobSnapshot submitAndWatch(ClientRequest request,
            Consumer<UUID> onSubmitted, Consumer<JobSnapshot> onSnapshot) throws Exception {
        return submitAndWatchInternal(request, null, onSubmitted, onSnapshot);
    }

    public static JobSnapshot submitAndWatch(ClientRequest request, BigDecimal brlPerUsd,
            Consumer<UUID> onSubmitted, Consumer<JobSnapshot> onSnapshot) throws Exception {
        Objects.requireNonNull(brlPerUsd, "brlPerUsd");
        if (brlPerUsd.signum() <= 0) {
            throw new IllegalArgumentException("Cotação BRL por USD deve ser positiva.");
        }
        return submitAndWatchInternal(request, brlPerUsd, onSubmitted, onSnapshot);
    }

    private static JobSnapshot submitAndWatchInternal(ClientRequest request, BigDecimal brlPerUsd,
            Consumer<UUID> onSubmitted, Consumer<JobSnapshot> onSnapshot) throws Exception {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(onSubmitted, "onSubmitted");
        Objects.requireNonNull(onSnapshot, "onSnapshot");
        PricingService service = connect(request.host(), request.rmiPort());
        UUID id = brlPerUsd == null
                ? service.submit(request.parameters(), request.mode())
                : service.submit(request.parameters(), request.mode(), brlPerUsd);
        onSubmitted.accept(id);
        return ProgressClient.watch(request.host(), service.progressPort(), id, onSnapshot);
    }

    public static boolean cancel(String host, int rmiPort, UUID id) throws Exception {
        return connect(host, rmiPort).cancel(Objects.requireNonNull(id, "id"));
    }

    public static boolean forget(String host, int rmiPort, UUID id) throws Exception {
        return connect(host, rmiPort).forget(Objects.requireNonNull(id, "id"));
    }

    private static PricingService connect(String host, int rmiPort) throws Exception {
        return (PricingService) LocateRegistry.getRegistry(host, rmiPort)
                .lookup(PricingService.NAME);
    }
}
