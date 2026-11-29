package br.uneb.montecarlo.client;

import br.uneb.montecarlo.model.OptionParameters;

/** Checks both CLI parameter formats and validation before network access. */
public final class ClientMainUnitCheck {
    private ClientMainUnitCheck() {
    }

    public static void main(String[] args) throws Exception {
        OptionParameters full = ClientMain.parseSubmitParameters(new String[] {
                "127.0.0.1", "1099", "submit", "DYNAMIC",
                "120", "110", "0.04", "0.35", "2", "8193", "123"
        });
        check(full.equals(new OptionParameters(120, 110, 0.04, 0.35, 2, 8193, 123)),
                "full CLI input did not preserve all parameters");

        OptionParameters legacy = ClientMain.parseSubmitParameters(new String[] {
                "127.0.0.1", "1099", "submit", "STATIC", "8193", "42"
        });
        check(legacy.equals(new OptionParameters(100, 100, 0.05, 0.2, 1, 8193, 42)),
                "legacy defaults changed");

        expectInvalid(new String[] {"127.0.0.1", "1", "submit", "STATIC",
                "120", "110", "0.04", "-0.1", "2", "8193", "123"});
        expectInvalid(new String[] {"127.0.0.1", "1", "submit", "STATIC", "8193"});
        expectInvalid(new String[] {"127.0.0.1", "1", "submit", "UNKNOWN", "8193", "42"});
        expectInvalid(new String[] {"127.0.0.1", "1", "status", "not-a-uuid"});
        System.out.println("Client CLI unit checks passed.");
    }

    private static void expectInvalid(String[] args) throws Exception {
        try {
            ClientMain.main(args);
            throw new AssertionError("invalid CLI input was accepted");
        } catch (IllegalArgumentException expected) {
            // Validation must happen before the inaccessible RMI port is used.
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
