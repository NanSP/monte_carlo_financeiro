#pragma OPENCL EXTENSION cl_khr_fp64 : enable

#define GAMMA 0x9E3779B97F4A7C15UL

ulong mix64(ulong value) {
    value = (value ^ (value >> 30)) * 0xBF58476D1CE4E5B9UL;
    value = (value ^ (value >> 27)) * 0x94D049BB133111EBUL;
    return value ^ (value >> 31);
}

double unit_open(ulong bits) {
    return (convert_double(bits >> 11) + 0.5) * 0x1.0p-53;
}

__kernel void discounted_payoffs(__global double *output, ulong seed, ulong start,
        double initial_price, double strike_price, double rate, double volatility,
        double maturity) {
    ulong index = start + (ulong) get_global_id(0);
    ulong key = seed + GAMMA * (index + 1UL);
    double u1 = unit_open(mix64(key));
    double u2 = unit_open(mix64(key + GAMMA));
    double z = sqrt(-2.0 * log(u1)) * cos(2.0 * 3.14159265358979323846 * u2);
    double drift = (rate - 0.5 * volatility * volatility) * maturity;
    double diffusion = volatility * sqrt(maturity);
    double terminal = initial_price * exp(drift + diffusion * z);
    output[get_global_id(0)] = exp(-rate * maturity) * fmax(terminal - strike_price, 0.0);
}
