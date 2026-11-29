package br.uneb.montecarlo.client;

import java.rmi.registry.LocateRegistry;
import java.util.UUID;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.model.OptionParameters;

/** Small CLI for submission, tracking, inspection and cancellation. */
public final class ClientMain {
    private ClientMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            throw new IllegalArgumentException(
                    "usage: ClientMain host rmiPort submit MODE trajectories seed | status UUID | cancel UUID | forget UUID");
        }
        String host = args[0];
        PricingService service = (PricingService) LocateRegistry.getRegistry(host, Integer.parseInt(args[1]))
                .lookup(PricingService.NAME);
        if (!args[2].equalsIgnoreCase("submit") && args.length != 4) {
            throw new IllegalArgumentException("status, cancel and forget require one UUID");
        }
        switch (args[2].toLowerCase(java.util.Locale.ROOT)) {
            case "submit" -> {
                if (args.length != 6) throw new IllegalArgumentException("submit MODE trajectories seed");
                EngineMode mode = EngineMode.valueOf(args[3].toUpperCase(java.util.Locale.ROOT));
                OptionParameters parameters = new OptionParameters(100, 100, 0.05, 0.2, 1,
                        Long.parseLong(args[4]), Long.parseLong(args[5]));
                UUID id = service.submit(parameters, mode);
                System.out.println("job=" + id);
                JobSnapshot result = ProgressClient.watch(host, service.progressPort(), id,
                        snapshot -> System.out.printf("%s %.1f%% partial=%s%n",
                                snapshot.status(), 100 * snapshot.progress(), snapshot.partialEstimate()));
                System.out.println("result=" + result.result() + " error=" + result.error());
            }
            case "status" -> System.out.println(service.snapshot(UUID.fromString(args[3])));
            case "cancel" -> System.out.println(service.cancel(UUID.fromString(args[3])));
            case "forget" -> System.out.println(service.forget(UUID.fromString(args[3])));
            default -> throw new IllegalArgumentException("unknown command: " + args[2]);
        }
    }
}
