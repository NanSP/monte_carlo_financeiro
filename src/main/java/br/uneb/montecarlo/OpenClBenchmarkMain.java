package br.uneb.montecarlo;

import java.util.Arrays;
import java.util.Locale;

import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.opencl.OpenClPricingEngine;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** Measures the complete OpenCL engine call and checks it against sequential pricing. */
public final class OpenClBenchmarkMain {
    private static final double TOLERANCE = 0.0001;

    private OpenClBenchmarkMain() {
    }

    public static void main(String[] args) {
        if (args.length != 3) {
            throw new IllegalArgumentException(
                    "Usage: OpenClBenchmarkMain trajectories repetitions seed");
        }
        long trajectories = Long.parseLong(args[0]);
        int repetitions = Integer.parseInt(args[1]);
        long seed = Long.parseLong(args[2]);
        if (repetitions <= 0) {
            throw new IllegalArgumentException("repetitions must be positive");
        }
        OptionParameters parameters = new OptionParameters(
                100, 100, 0.05, 0.2, 1, trajectories, seed);
        PriceEstimate reference = new SequentialPricingEngine().price(parameters);
        OpenClPricingEngine engine = new OpenClPricingEngine();
        long[] durations = new long[repetitions];
        PriceEstimate result = null;
        PriceEstimate previous = null;
        for (int i = 0; i < repetitions; i++) {
            long start = System.nanoTime();
            result = engine.price(parameters);
            durations[i] = System.nanoTime() - start;
            if (!matches(reference, result)) {
                throw new IllegalStateException("OpenCL result differs from sequential");
            }
            if (i > 0 && !result.equals(previous)) {
                throw new IllegalStateException("OpenCL result changed between repetitions");
            }
            previous = result;
        }
        System.out.printf(Locale.ROOT, "OPENCL_RESULT,%d,%d,%d,%.6f,%.10f,%.10f,%.10f%n",
                trajectories, seed, repetitions, median(durations) / 1_000_000.0,
                result.price(), result.lower95(), result.upper95());
    }

    static boolean matches(PriceEstimate reference, PriceEstimate actual) {
        return reference.trajectories() == actual.trajectories()
                && Math.abs(reference.price() - actual.price()) <= TOLERANCE
                && Math.abs(reference.lower95() - actual.lower95()) <= TOLERANCE
                && Math.abs(reference.upper95() - actual.upper95()) <= TOLERANCE
                && Math.abs(reference.standardError() - actual.standardError()) <= TOLERANCE;
    }

    static double median(long[] values) {
        if (values.length == 0) {
            throw new IllegalArgumentException("durations must not be empty");
        }
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle]
                : sorted[middle - 1] / 2.0 + sorted[middle] / 2.0;
    }
}
