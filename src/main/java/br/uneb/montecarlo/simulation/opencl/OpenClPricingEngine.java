package br.uneb.montecarlo.simulation.opencl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import br.uneb.montecarlo.model.OptionParameters;
import br.uneb.montecarlo.model.PriceEstimate;
import br.uneb.montecarlo.simulation.PricingEngine;
import br.uneb.montecarlo.simulation.ProgressListener;
import br.uneb.montecarlo.simulation.RunningMoments;
import br.uneb.montecarlo.simulation.SimulationKernel;
import org.jocl.CL;
import org.jocl.Pointer;
import org.jocl.Sizeof;
import org.jocl.cl_command_queue;
import org.jocl.cl_context;
import org.jocl.cl_context_properties;
import org.jocl.cl_device_id;
import org.jocl.cl_kernel;
import org.jocl.cl_mem;
import org.jocl.cl_platform_id;
import org.jocl.cl_program;

/** OpenCL payoff kernel with bounded host memory and ordered block reduction. */
public final class OpenClPricingEngine implements PricingEngine {
    private static final int BATCH = 65_536;

    @Override
    public PriceEstimate price(OptionParameters parameters) {
        return calculate(parameters, null);
    }

    @Override
    public PriceEstimate price(OptionParameters parameters, ProgressListener listener) {
        Objects.requireNonNull(listener, "listener");
        return calculate(parameters, listener);
    }

    private PriceEstimate calculate(OptionParameters parameters, ProgressListener listener) {
        Objects.requireNonNull(parameters, "parameters");
        CL.setExceptionsEnabled(true);
        cl_platform_id[] platforms = platforms();
        cl_device_id device = null;
        cl_platform_id platform = null;
        for (cl_platform_id candidate : platforms) {
            int[] count = {0};
            try {
                CL.clGetDeviceIDs(candidate, CL.CL_DEVICE_TYPE_ALL, 0, null, count);
            } catch (RuntimeException noDevice) {
                continue;
            }
            if (count[0] > 0) {
                cl_device_id[] devices = new cl_device_id[count[0]];
                CL.clGetDeviceIDs(candidate, CL.CL_DEVICE_TYPE_ALL, devices.length, devices, null);
                for (cl_device_id possible : devices) {
                    long[] fp64 = {0};
                    try {
                        CL.clGetDeviceInfo(possible, CL.CL_DEVICE_DOUBLE_FP_CONFIG,
                                Sizeof.cl_long, Pointer.to(fp64), null);
                    } catch (RuntimeException unsupported) {
                        continue;
                    }
                    if (fp64[0] != 0) {
                        platform = candidate;
                        device = possible;
                        break;
                    }
                }
            }
            if (device != null) break;
        }
        if (device == null) throw new IllegalStateException("no OpenCL device with FP64 support");

        cl_context context = null;
        cl_command_queue queue = null;
        cl_program program = null;
        cl_kernel kernel = null;
        cl_mem outputBuffer = null;
        try {
            cl_context_properties properties = new cl_context_properties();
            properties.addProperty(CL.CL_CONTEXT_PLATFORM, platform);
            context = CL.clCreateContext(properties, 1, new cl_device_id[] {device},
                    null, null, null);
            queue = CL.clCreateCommandQueue(context, device, 0, null);
            String source = loadSource();
            program = CL.clCreateProgramWithSource(context, 1, new String[] {source}, null, null);
            CL.clBuildProgram(program, 0, null, null, null, null);
            kernel = CL.clCreateKernel(program, "discounted_payoffs", null);
            outputBuffer = CL.clCreateBuffer(context, CL.CL_MEM_WRITE_ONLY,
                    (long) BATCH * Sizeof.cl_double, null, null);
            CL.clSetKernelArg(kernel, 0, Sizeof.cl_mem, Pointer.to(outputBuffer));
            CL.clSetKernelArg(kernel, 1, Sizeof.cl_ulong, Pointer.to(new long[] {parameters.seed()}));
            CL.clSetKernelArg(kernel, 3, Sizeof.cl_double,
                    Pointer.to(new double[] {parameters.initialPrice()}));
            CL.clSetKernelArg(kernel, 4, Sizeof.cl_double,
                    Pointer.to(new double[] {parameters.strikePrice()}));
            CL.clSetKernelArg(kernel, 5, Sizeof.cl_double,
                    Pointer.to(new double[] {parameters.annualRiskFreeRate()}));
            CL.clSetKernelArg(kernel, 6, Sizeof.cl_double,
                    Pointer.to(new double[] {parameters.annualVolatility()}));
            CL.clSetKernelArg(kernel, 7, Sizeof.cl_double,
                    Pointer.to(new double[] {parameters.maturityYears()}));

            RunningMoments total = new RunningMoments();
            RunningMoments block = new RunningMoments();
            double[] payoffs = new double[BATCH];
            long trajectories = parameters.trajectories();
            for (long start = 0; start < trajectories; ) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new java.util.concurrent.CancellationException("OpenCL pricing interrupted");
                }
                int count = (int) Math.min(BATCH, trajectories - start);
                CL.clSetKernelArg(kernel, 2, Sizeof.cl_ulong, Pointer.to(new long[] {start}));
                CL.clEnqueueNDRangeKernel(queue, kernel, 1, null, new long[] {count},
                        null, 0, null, null);
                CL.clEnqueueReadBuffer(queue, outputBuffer, CL.CL_TRUE, 0,
                        (long) count * Sizeof.cl_double, Pointer.to(payoffs), 0, null, null);
                for (int i = 0; i < count; i++) {
                    block.add(payoffs[i]);
                    long completed = start + i + 1;
                    if (completed % SimulationKernel.BLOCK_SIZE == 0 || completed == trajectories) {
                        total.merge(block);
                        block = new RunningMoments();
                        if (listener != null) listener.onProgress(completed, total.estimate());
                    }
                }
                start += count;
            }
            return total.estimate();
        } finally {
            if (outputBuffer != null) CL.clReleaseMemObject(outputBuffer);
            if (kernel != null) CL.clReleaseKernel(kernel);
            if (program != null) CL.clReleaseProgram(program);
            if (queue != null) CL.clReleaseCommandQueue(queue);
            if (context != null) CL.clReleaseContext(context);
        }
    }

    private static cl_platform_id[] platforms() {
        int[] count = {0};
        CL.clGetPlatformIDs(0, null, count);
        if (count[0] == 0) throw new IllegalStateException("no OpenCL platform");
        cl_platform_id[] platforms = new cl_platform_id[count[0]];
        CL.clGetPlatformIDs(platforms.length, platforms, null);
        return platforms;
    }

    private static String loadSource() {
        try (InputStream stream = OpenClPricingEngine.class.getResourceAsStream("/opencl/monte_carlo.cl")) {
            if (stream == null) throw new IllegalStateException("OpenCL kernel resource missing");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read OpenCL kernel", e);
        }
    }
}
