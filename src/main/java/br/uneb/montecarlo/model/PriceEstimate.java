package br.uneb.montecarlo.model;

import java.io.Serializable;

/** Estimated call price and a normal-approximation 95% confidence interval. */
public record PriceEstimate(
        double price,
        double lower95,
        double upper95,
        double standardError,
        long trajectories) implements Serializable {
}
