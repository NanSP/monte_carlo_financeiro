package br.uneb.montecarlo;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;

/** Exercises the public benchmark command across a canonical block boundary. */
public final class OpenClBenchmarkRegressionCheck {
    private OpenClBenchmarkRegressionCheck() {
    }

    public static void main(String[] args) {
        PrintStream original = System.out;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream captured = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            System.setOut(captured);
            OpenClBenchmarkMain.main(new String[] {"8193", "2", "42"});
        } finally {
            System.setOut(original);
        }
        String[] fields = bytes.toString(StandardCharsets.UTF_8).trim().split(",");
        if (fields.length != 8 || !"OPENCL_RESULT".equals(fields[0])
                || !"8193".equals(fields[1]) || !"42".equals(fields[2])
                || !"2".equals(fields[3])
                || Double.parseDouble(fields[4]) <= 0.0) {
            throw new AssertionError("invalid OpenCL benchmark output: "
                    + bytes.toString(StandardCharsets.UTF_8));
        }
        OptionParameters parameters = new OptionParameters(100, 100, 0.05, 0.2, 1, 8193, 42);
        PriceEstimate reference = new SequentialPricingEngine().price(parameters);
        for (int i = 0; i < 3; i++) {
            double actual = Double.parseDouble(fields[5 + i]);
            double expected = switch (i) {
                case 0 -> reference.price();
                case 1 -> reference.lower95();
                default -> reference.upper95();
            };
            if (Math.abs(actual - expected) > 0.0001) {
                throw new AssertionError(String.format(Locale.ROOT,
                        "OpenCL benchmark estimate differs at field %d", i));
            }
        }
        System.out.println("OpenCL benchmark regression checks passed.");
    }
}