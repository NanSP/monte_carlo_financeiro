package br.uneb.montecarlo.server;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.Objects;
import java.util.UUID;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.api.PricingService;
import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.simulation.PricingEngine;
import br.uneb.montecarlo.simulation.opencl.OpenClPricingEngine;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;
import br.uneb.montecarlo.simulation.threads.ThreadedPricingEngine;
import br.uneb.montecarlo.simulation.threads.ThreadedPricingEngine.Distribution;

/** Exposes the bounded coordinator to RMI clients. */
public final class PricingServiceImpl extends UnicastRemoteObject implements PricingService {
    private final JobCoordinator coordinator;
    private final int progressPort;
    private final PricingEngine sequential;
    private final PricingEngine staticEngine;
    private final PricingEngine dynamicEngine;
    private final PricingEngine openClEngine;

    public PricingServiceImpl(JobCoordinator coordinator, int progressPort, int workers, int servicePort)
            throws RemoteException {
        super(servicePort);
        if (progressPort <= 0 || progressPort > 65535 || workers <= 0) {
            throw new IllegalArgumentException("invalid port or worker count");
        }
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.progressPort = progressPort;
        sequential = new SequentialPricingEngine();
        staticEngine = new ThreadedPricingEngine(workers, Distribution.STATIC);
        dynamicEngine = new ThreadedPricingEngine(workers, Distribution.DYNAMIC);
        openClEngine = new OpenClPricingEngine();
    }

    @Override
    public UUID submit(OptionParameters parameters, EngineMode mode) {
        return submitValidated(parameters, mode, null);
    }

    @Override
    public UUID submit(OptionParameters parameters, EngineMode mode, BigDecimal brlPerUsd) {
        Objects.requireNonNull(brlPerUsd, "brlPerUsd");
        if (brlPerUsd.signum() <= 0) {
            throw new IllegalArgumentException("BRL per USD rate must be positive");
        }
        return submitValidated(parameters, mode, brlPerUsd);
    }

    private UUID submitValidated(OptionParameters parameters, EngineMode mode,
            BigDecimal brlPerUsd) {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(parameters, "parameters");
        // Record deserialization bypasses its constructor; validate untrusted RMI input again.
        parameters = new OptionParameters(parameters.initialPrice(), parameters.strikePrice(),
                parameters.annualRiskFreeRate(), parameters.annualVolatility(),
                parameters.maturityYears(), parameters.trajectories(), parameters.seed());
        PricingEngine engine = switch (mode) {
            case SEQUENTIAL -> sequential;
            case STATIC -> staticEngine;
            case DYNAMIC -> dynamicEngine;
            case OPENCL -> openClEngine;
        };
        return coordinator.submit(parameters, engine, mode, brlPerUsd);
    }

    @Override
    public JobSnapshot snapshot(UUID id) {
        return coordinator.snapshot(id);
    }

    @Override
    public boolean cancel(UUID id) {
        return coordinator.cancel(id);
    }

    @Override
    public boolean forget(UUID id) {
        return coordinator.forget(id);
    }

    @Override
    public int progressPort() {
        return progressPort;
    }
}
