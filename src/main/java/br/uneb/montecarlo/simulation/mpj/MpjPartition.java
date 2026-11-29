package br.uneb.montecarlo.simulation.mpj;

/** Stable assignment of canonical trajectory blocks to MPI ranks. */
public final class MpjPartition {
    private MpjPartition() {
    }

    public static int owner(long blockIndex, int ranks) {
        if (blockIndex < 0 || ranks <= 0) throw new IllegalArgumentException("invalid partition");
        return (int) (blockIndex % ranks);
    }
}
