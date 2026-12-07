package br.uneb.montecarlo.coordinator;

import java.util.Objects;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.model.OptionParameters;

/** Read-only server view of submitted input and its latest state. */
public record JobDetails(OptionParameters parameters, JobSnapshot snapshot, EngineMode mode) {
    public JobDetails {
        Objects.requireNonNull(parameters, "parameters");
        Objects.requireNonNull(snapshot, "snapshot");
    }
}
