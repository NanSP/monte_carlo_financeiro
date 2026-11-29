package br.uneb.montecarlo;

import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.opencl.OpenClPricingEngine;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** Unit checks for the OpenCL payoff kernel on small, controlled inputs. */
public final class OpenClUnitCheck {
    private OpenClUnitCheck() {
    }

    public static void main(String[] args) {
        OpenClPricingEngine opencl = new OpenClPricingEngine();
        SequentialPricingEngine reference = new SequentialPricingEngine();
        OptionParameters two = new OptionParameters(100, 105, 0.03, 0.2, 1, 2, 42);
        close(reference.price(two), opencl.price(two), 0.0001, "two trajectories");

        OptionParameters deterministic = new OptionParameters(100, 90, 0.05, 0, 1, 17, 7);
        close(reference.price(deterministic), opencl.price(deterministic), 0.0001,
                "zero volatility");
        System.out.println("OpenCL unit checks passed.");
    }

    static void close(PriceEstimate expected, PriceEstimate actual, double tolerance, String label) {
        if (actual.trajectories() != expected.trajectories()
                || Math.abs(actual.price() - expected.price()) > tolerance
                || Math.abs(actual.lower95() - expected.lower95()) > tolerance
                || Math.abs(actual.upper95() - expected.upper95()) > tolerance
                || Math.abs(actual.standardError() - expected.standardError()) > tolerance) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }
}
