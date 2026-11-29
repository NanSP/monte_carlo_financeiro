package br.uneb.montecarlo.client;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.UUID;

import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.server.PricingServiceImpl;
import br.uneb.montecarlo.server.ProgressTcpServer;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** Runs the full and legacy CLI forms through real RMI and TCP. */
public final class ClientMainRegressionCheck {
    private ClientMainRegressionCheck() {
    }

    public static void main(String[] args) throws Exception {
        int rmiPort;
        try (ServerSocket reserve = new ServerSocket(0)) {
            rmiPort = reserve.getLocalPort();
        }
        try (JobCoordinator coordinator = new JobCoordinator(1, 2);
                ProgressTcpServer tcp = new ProgressTcpServer(coordinator, 0, 2)) {
            PricingServiceImpl service = new PricingServiceImpl(coordinator, tcp.port(), 2, 0);
            Registry registry = LocateRegistry.createRegistry(rmiPort);
            try {
                registry.bind(PricingService.NAME, service);
                String host = "127.0.0.1";
                PricingService remote = (PricingService) LocateRegistry.getRegistry(host, rmiPort)
                        .lookup(PricingService.NAME);
                checkSubmission(remote, new String[] {
                        host, Integer.toString(rmiPort), "submit", "SEQUENTIAL",
                        "120", "110", "0.04", "0.35", "2", "8193", "123"
                }, new OptionParameters(120, 110, 0.04, 0.35, 2, 8193, 123));
                checkSubmission(remote, new String[] {
                        host, Integer.toString(rmiPort), "submit", "SEQUENTIAL", "8193", "42"
                }, new OptionParameters(100, 100, 0.05, 0.2, 1, 8193, 42));
            } finally {
                registry.unbind(PricingService.NAME);
                UnicastRemoteObject.unexportObject(service, true);
                UnicastRemoteObject.unexportObject(registry, true);
            }
        }
        System.out.println("Client CLI regression checks passed.");
    }

    private static void checkSubmission(PricingService remote, String[] args,
            OptionParameters expectedParameters) throws Exception {
        String output = capture(args);
        String jobLine = output.lines().filter(line -> line.startsWith("job="))
                .findFirst().orElseThrow(() -> new AssertionError("client did not print job ID"));
        UUID id = UUID.fromString(jobLine.substring(4));
        var snapshot = remote.snapshot(id);
        if (snapshot.status() != JobStatus.SUCCEEDED
                || !new SequentialPricingEngine().price(expectedParameters).equals(snapshot.result())
                || !output.contains("result=")) {
            throw new AssertionError("CLI submission used wrong parameters or missed the result: "
                    + output);
        }
        String host = args[0];
        String port = args[1];
        String status = capture(new String[] {host, port, "status", id.toString()});
        if (!status.contains(id.toString()) || !status.contains("SUCCEEDED")) {
            throw new AssertionError("CLI status did not show the completed job: " + status);
        }
        String forgotten = capture(new String[] {host, port, "forget", id.toString()});
        if (!"true".equals(forgotten.trim())) {
            throw new AssertionError("CLI forget did not release the job: " + forgotten);
        }
    }

    private static String capture(String[] args) throws Exception {
        PrintStream original = System.out;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream captured = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            System.setOut(captured);
            ClientMain.main(args);
        } finally {
            System.setOut(original);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
