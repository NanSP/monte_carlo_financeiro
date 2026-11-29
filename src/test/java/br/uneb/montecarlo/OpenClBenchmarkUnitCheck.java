package br.uneb.montecarlo;

import br.uneb.montecarlo.model.PriceEstimate;

/** Small deterministic checks for benchmark validation and summary math. */
public final class OpenClBenchmarkUnitCheck {
    private OpenClBenchmarkUnitCheck() {
    }

    public static void main(String[] args) {
        if (OpenClBenchmarkMain.median(new long[] {9, 1, 5}) != 5.0
                || OpenClBenchmarkMain.median(new long[] {10, 2, 8, 4}) != 6.0) {
            throw new AssertionError("median calculation is wrong");
        }
        try {
            OpenClBenchmarkMain.median(new long[0]);
            throw new AssertionError("empty durations accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        PriceEstimate reference = new PriceEstimate(10, 9, 11, 0.5, 100);
        if (!OpenClBenchmarkMain.matches(reference,
                new PriceEstimate(10.00005, 9.00005, 11.00005, 0.50005, 100))) {
            throw new AssertionError("valid OpenCL rounding was rejected");
        }
        if (OpenClBenchmarkMain.matches(reference,
                new PriceEstimate(10, 9, 11, 0.5, 99))
                || OpenClBenchmarkMain.matches(reference,
                new PriceEstimate(10.001, 9, 11, 0.5, 100))) {
            throw new AssertionError("invalid OpenCL estimate was accepted");
        }
        try {
            OpenClBenchmarkMain.main(new String[] {"8193", "0", "42"});
            throw new AssertionError("zero repetitions accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
        System.out.println("OpenCL benchmark unit checks passed.");
    }
}