package br.uneb.montecarlo.client;

import java.rmi.registry.LocateRegistry;
import java.util.Locale;
import java.util.UUID;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.model.OptionParameters;

/** Small CLI for submission, tracking, inspection and cancellation. */
public final class ClientMain {
    private static final String USAGE = "usage: ClientMain host rmiPort "
            + "submit MODE trajectories seed | "
            + "submit MODE initialPrice strikePrice annualRiskFreeRate annualVolatility "
            + "maturityYears trajectories seed | status UUID | cancel UUID | forget UUID";

    private ClientMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            throw new IllegalArgumentException(USAGE);
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        if (host.isBlank() || port < 1 || port > 65_535) {
            throw new IllegalArgumentException("host must not be blank and rmiPort must be 1..65535");
        }

        String command = args[2].toLowerCase(Locale.ROOT);
        EngineMode mode = null;
        OptionParameters parameters = null;
        UUID id = null;
        switch (command) {
            case "submit" -> {
                if (args.length != 6 && args.length != 11) {
                    throw new IllegalArgumentException(USAGE);
                }
                mode = EngineMode.valueOf(args[3].toUpperCase(Locale.ROOT));
                parameters = parseSubmitParameters(args);
            }
            case "status", "cancel", "forget" -> {
                if (args.length != 4) {
                    throw new IllegalArgumentException(command + " requires one UUID");
                }
                id = UUID.fromString(args[3]);
            }
            default -> throw new IllegalArgumentException("unknown command: " + args[2]);
        }

        PricingService service = (PricingService) LocateRegistry.getRegistry(host, port)
                .lookup(PricingService.NAME);
        switch (command) {
            case "submit" -> {
                UUID jobId = service.submit(parameters, mode);
                System.out.println("job=" + jobId);
                JobSnapshot result = ProgressClient.watch(host, service.progressPort(), jobId,
                        snapshot -> System.out.printf("%s %.1f%% partial=%s%n",
                                snapshot.status(), 100 * snapshot.progress(), snapshot.partialEstimate()));
                System.out.println("result=" + result.result() + " error=" + result.error());
            }
            case "status" -> System.out.println(service.snapshot(id));
            case "cancel" -> System.out.println(service.cancel(id));
            case "forget" -> System.out.println(service.forget(id));
            default -> throw new AssertionError("validated command changed");
        }
    }

    static OptionParameters parseSubmitParameters(String[] args) {
        if (args.length == 6) {
            return new OptionParameters(100, 100, 0.05, 0.2, 1,
                    Long.parseLong(args[4]), Long.parseLong(args[5]));
        }
        if (args.length == 11) {
            return new OptionParameters(
                    Double.parseDouble(args[4]), Double.parseDouble(args[5]),
                    Double.parseDouble(args[6]), Double.parseDouble(args[7]),
                    Double.parseDouble(args[8]), Long.parseLong(args[9]),
                    Long.parseLong(args[10]));
        }
        throw new IllegalArgumentException(USAGE);
    }
}
