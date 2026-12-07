package br.uneb.montecarlo.api;

import java.math.BigDecimal;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.UUID;

import br.uneb.montecarlo.coordinator.JobSnapshot;
import br.uneb.montecarlo.model.OptionParameters;

/** RMI control plane. Progress snapshots are streamed by the TCP endpoint. */
public interface PricingService extends Remote {
    String NAME = "MonteCarloPricing";

    UUID submit(OptionParameters parameters, EngineMode mode) throws RemoteException;

    UUID submit(OptionParameters parameters, EngineMode mode,
            BigDecimal brlPerUsd) throws RemoteException;

    JobSnapshot snapshot(UUID id) throws RemoteException;

    boolean cancel(UUID id) throws RemoteException;

    boolean forget(UUID id) throws RemoteException;

    int progressPort() throws RemoteException;
}
