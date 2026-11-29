package br.uneb.montecarlo.simulation.mpj;

import java.util.Locale;

import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.RunningMoments;
import br.uneb.montecarlo.simulation.SimulationKernel;
import br.uneb.montecarlo.simulation.sequential.SequentialPricingEngine;
import mpi.MPI;

/** MPJ Express entry point: Bcast parameters, Send/Recv block states, ordered reduction. */
public final class MpjPricingMain {
    private static final int BLOCK_TAG = 71;

    private MpjPricingMain() {
    }

    public static void main(String[] originalArgs) throws Exception {
        String[] args = MPI.Init(originalArgs);
        try {
            int rank = MPI.COMM_WORLD.Rank();
            int ranks = MPI.COMM_WORLD.Size();
            double[] values = new double[5];
            long[] meta = new long[2];
            boolean verify = false;
            if (rank == 0) {
                try {
                    if (args.length != 7 && args.length != 8) {
                        throw new IllegalArgumentException(
                                "expected S0 K rate volatility years trajectories seed [--verify]");
                    }
                    values[0] = Double.parseDouble(args[0]);
                    values[1] = Double.parseDouble(args[1]);
                    values[2] = Double.parseDouble(args[2]);
                    values[3] = Double.parseDouble(args[3]);
                    values[4] = Double.parseDouble(args[4]);
                    meta[0] = Long.parseLong(args[5]);
                    meta[1] = Long.parseLong(args[6]);
                    verify = args.length == 8 && "--verify".equals(args[7]);
                    if (args.length == 8 && !verify) throw new IllegalArgumentException("unknown option");
                    new OptionParameters(values[0], values[1], values[2], values[3], values[4],
                            meta[0], meta[1]);
                } catch (RuntimeException invalid) {
                    meta[0] = -1;
                    System.err.println("Invalid MPJ parameters: " + invalid.getMessage());
                }
            }
            MPI.COMM_WORLD.Bcast(meta, 0, meta.length, MPI.LONG, 0);
            MPI.COMM_WORLD.Bcast(values, 0, values.length, MPI.DOUBLE, 0);
            if (meta[0] < 2) throw new IllegalArgumentException("invalid parameters");
            OptionParameters parameters = new OptionParameters(values[0], values[1], values[2],
                    values[3], values[4], meta[0], meta[1]);

            MPI.COMM_WORLD.Barrier();
            long start = System.nanoTime();
            PriceEstimate estimate = calculate(parameters, rank, ranks);
            if (rank == 0) {
                double milliseconds = (System.nanoTime() - start) / 1_000_000.0;
                System.out.printf(Locale.ROOT, "MPJ_RESULT,%d,%d,%.10f,%.10f,%.10f,%.3f%n",
                        ranks, parameters.trajectories(), estimate.price(),
                        estimate.lower95(), estimate.upper95(), milliseconds);
                if (verify) {
                    PriceEstimate reference = new SequentialPricingEngine().price(parameters);
                    if (!reference.equals(estimate)) {
                        throw new IllegalStateException("MPJ result differs from sequential: " + estimate);
                    }
                    System.out.println("MPJ_CHECK=PASS");
                }
            }
        } finally {
            MPI.Finalize();
        }
    }

    private static PriceEstimate calculate(OptionParameters parameters, int rank, int ranks)
            throws Exception {
        long blocks = SimulationKernel.blockCount(parameters.trajectories());
        SimulationKernel kernel = new SimulationKernel(parameters);
        if (rank != 0) {
            for (long block = rank; block < blocks; block += ranks) {
                RunningMoments moments = kernel.block(SimulationKernel.blockStart(block),
                        SimulationKernel.blockEnd(block, parameters.trajectories()));
                double[] state = {moments.count(), moments.mean(), moments.m2()};
                MPI.COMM_WORLD.Send(state, 0, state.length, MPI.DOUBLE, 0, BLOCK_TAG);
            }
            return null;
        }

        RunningMoments total = new RunningMoments();
        for (long block = 0; block < blocks; block++) {
            int owner = MpjPartition.owner(block, ranks);
            RunningMoments moments;
            if (owner == 0) {
                moments = kernel.block(SimulationKernel.blockStart(block),
                        SimulationKernel.blockEnd(block, parameters.trajectories()));
            } else {
                double[] state = new double[3];
                MPI.COMM_WORLD.Recv(state, 0, state.length, MPI.DOUBLE, owner, BLOCK_TAG);
                long count = (long) state[0];
                long expected = SimulationKernel.blockEnd(block, parameters.trajectories())
                        - SimulationKernel.blockStart(block);
                if (count != expected || state[0] != count) {
                    throw new IllegalStateException("invalid block count from rank " + owner);
                }
                moments = RunningMoments.fromState(count, state[1], state[2]);
            }
            total.merge(moments);
        }
        return total.estimate();
    }
}
