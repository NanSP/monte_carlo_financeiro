package br.uneb.montecarlo.ui;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.model.OptionParameters;

/** Validates the desktop form before any network connection is opened. */
public final class DesktopInputUnitCheck {
    private DesktopInputUnitCheck() {
    }

    public static void main(String[] args) throws Exception {
        ClientRequest request = ClientRequest.parse(" 127.0.0.1 ", " 1099 ", " dynamic ",
                "120", "110", "0.04", "0.35", "2", "8193", "123");
        check("127.0.0.1".equals(request.host()) && request.rmiPort() == 1099
                && request.mode() == EngineMode.DYNAMIC
                && request.parameters().equals(
                        new OptionParameters(120, 110, 0.04, 0.35, 2, 8193, 123)),
                "form did not preserve the entered input");

        invalid(() -> ClientRequest.parse("", "1099", "STATIC",
                "100", "100", "0.05", "0.2", "1", "8193", "42"));
        invalid(() -> ClientRequest.parse("localhost", "70000", "STATIC",
                "100", "100", "0.05", "0.2", "1", "8193", "42"));
        invalid(() -> ClientRequest.parse("localhost", "1099", "STATIC",
                "100", "100", "0.05", "-0.2", "1", "8193", "42"));
        invalid(() -> ClientRequest.parse("localhost", "1099", "STATIC",
                "100", "100", "0.05", "0.2", "1", "abc", "42"));
        invalid(() -> ClientRequest.parse("localhost", "1099", "UNKNOWN",
                "100", "100", "0.05", "0.2", "1", "8193", "42"));
        invalid(() -> ServerController.start(-1, 0, 0, 1, 1, 1));
        invalid(() -> ServerController.start(1099, 1099, 0, 1, 1, 1));
        System.out.println("Desktop input unit checks passed.");
    }

    private static void invalid(ThrowingAction action) throws Exception {
        try {
            action.run();
            throw new AssertionError("invalid input was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected before network or listener startup.
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }
}
