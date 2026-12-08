package br.uneb.montecarlo.ui;

import java.util.Locale;
import java.util.Objects;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.model.OptionParameters;

/** Validated values entered in the client window. */
public record ClientRequest(String host, int rmiPort, EngineMode mode,
        OptionParameters parameters) {
    public ClientRequest {
        Objects.requireNonNull(host, "host");
        host = host.trim();
        if (host.isEmpty()) throw new IllegalArgumentException("Informe o host do servidor.");
        if (rmiPort < 1 || rmiPort > 65_535) {
            throw new IllegalArgumentException("A porta RMI deve estar entre 1 e 65535.");
        }
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(parameters, "parameters");
    }

    public static ClientRequest parse(String host, String port, String mode,
            String initialPrice, String strikePrice, String rate, String volatility,
            String years, String trajectories, String seed) {
        try {
            return new ClientRequest(host, Integer.parseInt(port.trim()),
                    EngineMode.valueOf(mode.trim().toUpperCase(Locale.ROOT)),
                    new OptionParameters(Double.parseDouble(initialPrice.trim()),
                            Double.parseDouble(strikePrice.trim()), Double.parseDouble(rate.trim()),
                            Double.parseDouble(volatility.trim()), Double.parseDouble(years.trim()),
                            Long.parseLong(trajectories.trim()), Long.parseLong(seed.trim())));
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Use números válidos; decimais usam ponto.", invalid);
        }
    }
}
