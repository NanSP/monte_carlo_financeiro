package br.uneb.montecarlo.server;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.CountDownLatch;

import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobCoordinator;

/** Starts one RMI control endpoint and one TCP progress endpoint. */
public final class ServerMain {
    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args.length != 5) {
            throw new IllegalArgumentException(
                    "usage: ServerMain [rmiPort tcpPort servicePort concurrentJobs queueCapacity]");
        }
        int rmiPort = args.length == 0 ? 1099 : Integer.parseInt(args[0]);
        int tcpPort = args.length == 0 ? 1101 : Integer.parseInt(args[1]);
        int servicePort = args.length == 0 ? 1100 : Integer.parseInt(args[2]);
        int concurrentJobs = args.length == 0 ? 4 : Integer.parseInt(args[3]);
        int queueCapacity = args.length == 0 ? 32 : Integer.parseInt(args[4]);
        int workers = Math.max(1, Runtime.getRuntime().availableProcessors());

        JobCoordinator coordinator = new JobCoordinator(concurrentJobs, queueCapacity);
        ProgressTcpServer progress = null;
        Registry registry = null;
        PricingServiceImpl service = null;
        try {
            progress = new ProgressTcpServer(coordinator, tcpPort, 32);
            service = new PricingServiceImpl(coordinator, progress.port(), workers, servicePort);
            registry = LocateRegistry.createRegistry(rmiPort);
            registry.bind(PricingService.NAME, service);
            ProgressTcpServer tcp = progress;
            Registry rmi = registry;
            PricingServiceImpl remote = service;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                tcp.close();
                coordinator.close();
                try { rmi.unbind(PricingService.NAME); } catch (Exception ignored) { }
                try { UnicastRemoteObject.unexportObject(remote, true); } catch (Exception ignored) { }
                try { UnicastRemoteObject.unexportObject(rmi, true); } catch (Exception ignored) { }
            }, "server-shutdown"));
            System.out.printf("RMI=%d TCP=%d service=%d%n", rmiPort, progress.port(), servicePort);
            new CountDownLatch(1).await();
        } catch (Exception e) {
            if (progress != null) progress.close();
            coordinator.close();
            if (service != null) UnicastRemoteObject.unexportObject(service, true);
            if (registry != null) UnicastRemoteObject.unexportObject(registry, true);
            throw e;
        }
    }
}
