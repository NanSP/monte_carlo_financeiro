package br.uneb.montecarlo;

import br.uneb.montecarlo.simulation.RunningMoments;
import br.uneb.montecarlo.simulation.mpj.MpjPartition;

/** Unit checks for MPI partitioning and transmitted block state. */
public final class MpjUnitCheck {
    private MpjUnitCheck() {
    }

    public static void main(String[] args) {
        check(MpjPartition.owner(0, 3) == 0, "first block");
        check(MpjPartition.owner(4, 3) == 1, "cyclic assignment");
        check(MpjPartition.owner(9_000_000_001L, 3) == 1, "long block index");
        expectInvalid(() -> MpjPartition.owner(-1, 3));
        expectInvalid(() -> MpjPartition.owner(0, 0));

        RunningMoments original = new RunningMoments();
        for (double value : new double[] {1, 2, 5, 11}) original.add(value);
        RunningMoments restored = RunningMoments.fromState(
                original.count(), original.mean(), original.m2());
        check(restored.estimate().equals(original.estimate()), "transmitted moments changed estimate");
        RunningMoments prefix = new RunningMoments();
        prefix.add(3);
        prefix.add(7);
        RunningMoments comparison = new RunningMoments();
        comparison.add(3);
        comparison.add(7);
        prefix.merge(restored);
        comparison.merge(original);
        check(prefix.estimate().equals(comparison.estimate()), "restored state changed reduction");
        expectInvalid(() -> RunningMoments.fromState(0, 0, 0));
        expectInvalid(() -> RunningMoments.fromState(2, Double.NaN, 1));
        expectInvalid(() -> RunningMoments.fromState(2, 1, -1));
        System.out.println("MPJ unit checks passed.");
    }

    private static void expectInvalid(Runnable action) {
        try {
            action.run();
            throw new AssertionError("invalid input was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
