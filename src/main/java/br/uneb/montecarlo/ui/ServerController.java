package br.uneb.montecarlo.ui;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobDetails;
import br.uneb.montecarlo.server.PricingServiceImpl;
import br.uneb.montecarlo.server.ProgressTcpServer;

/** Starts and owns the services shown in the server window. */
public final class ServerController implements AutoCloseable {
    private final int rmiPort;
    private final JobCoordinator coordinator;
    private final ProgressTcpServer progress;
    private final PricingServiceImpl service;
    private final Registry registry;
    private final AtomicBoolean closed = new AtomicBoolean();

    private ServerController(int rmiPort, JobCoordinator coordinator,
            ProgressTcpServer progress, PricingServiceImpl service, Registry registry) {
        this.rmiPort = rmiPort;
        this.coordinator = coordinator;
        this.progress = progress;
        this.service = service;
        this.registry = registry;
    }

    public static ServerController start(int rmiPort, int tcpPort, int servicePort,
            int maxConcurrent, int queueCapacity, int workers) throws Exception {
        if (rmiPort < 1 || rmiPort > 65_535 || tcpPort < 0 || tcpPort > 65_535
                || servicePort < 0 || servicePort > 65_535
                || (tcpPort != 0 && (tcpPort == rmiPort || tcpPort == servicePort))
                || (servicePort != 0 && servicePort == rmiPort)
                || maxConcurrent < 1 || queueCapacity < 1 || workers < 1) {
            throw new IllegalArgumentException("Portas ou limites do servidor inválidos.");
        }
        JobCoordinator coordinator = new JobCoordinator(maxConcurrent, queueCapacity);
        ProgressTcpServer progress = null;
        PricingServiceImpl service = null;
        Registry registry = null;
        try {
            progress = new ProgressTcpServer(coordinator, tcpPort, Math.max(32, maxConcurrent));
            service = new PricingServiceImpl(coordinator, progress.port(), workers, servicePort);
            registry = LocateRegistry.createRegistry(rmiPort);
            registry.bind(PricingService.NAME, service);
            return new ServerController(rmiPort, coordinator, progress, service, registry);
        } catch (Exception failure) {
            if (progress != null) progress.close();
            coordinator.close();
            unexport(service);
            unexport(registry);
            throw failure;
        }
    }

    public int rmiPort() {
        return rmiPort;
    }

    public int progressPort() {
        return progress.port();
    }

    public List<JobDetails> jobs() {
        return coordinator.listJobs();
    }

    public List<JobDetails> monitorJobs() {
        return coordinator.listMonitoredJobs();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        try {
            registry.unbind(PricingService.NAME);
        } catch (Exception ignored) {
            // The registry may already have been stopped.
        }
        progress.close();
        coordinator.close();
        unexport(service);
        unexport(registry);
    }

    private static void unexport(java.rmi.Remote remote) {
        if (remote == null) return;
        try {
            UnicastRemoteObject.unexportObject(remote, true);
        } catch (Exception ignored) {
            // A partially started endpoint may not be exported.
        }
    }
}
