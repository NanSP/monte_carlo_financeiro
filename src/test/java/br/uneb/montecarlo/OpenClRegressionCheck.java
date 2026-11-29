package br.uneb.montecarlo;

import java.util.concurrent.TimeUnit;

import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.opencl.OpenClPricingEngine;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** Regression across canonical block boundaries and the coordinator path. */
public final class OpenClRegressionCheck {
    private OpenClRegressionCheck() {
    }

    public static void main(String[] args) throws Exception {
        OpenClPricingEngine opencl = new OpenClPricingEngine();
        SequentialPricingEngine reference = new SequentialPricingEngine();
        for (long trajectories : new long[] {8_193, 16_385, 65_537}) {
            OptionParameters p = new OptionParameters(120, 110, 0.04, 0.35, 2,
                    trajectories, 123);
            PriceEstimate expected = reference.price(p);
            PriceEstimate actual = opencl.price(p);
            OpenClUnitCheck.close(expected, actual, 0.0001, "boundary " + trajectories);
            if (!actual.equals(opencl.price(p))) {
                throw new AssertionError("OpenCL result changed for a fixed seed");
            }
        }
        OptionParameters p = new OptionParameters(100, 100, 0.05, 0.2, 1, 8_193, 42);
        try (JobCoordinator coordinator = new JobCoordinator(1, 1)) {
            var id = coordinator.submit(p, opencl);
            var snapshot = coordinator.await(id, 15, TimeUnit.SECONDS);
            if (snapshot.status() != JobStatus.SUCCEEDED
                    || snapshot.completedTrajectories() != p.trajectories()) {
                throw new AssertionError("OpenCL coordinator job did not complete: " + snapshot);
            }
            OpenClUnitCheck.close(reference.price(p), snapshot.result(), 0.0001,
                    "coordinator result");
        }
        System.out.println("OpenCL regression checks passed.");
    }
}
