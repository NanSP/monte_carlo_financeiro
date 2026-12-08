package br.uneb.montecarlo.ui;

import java.math.BigDecimal;

/** Unit cases for explicit BRL/USD conversion and display rounding. */
public final class MoneyFormatterUnitCheck {
    private MoneyFormatterUnitCheck() {
    }

    public static void main(String[] args) {
        BigDecimal rate = MoneyFormatter.parseBrlPerUsd(" 5,20 ");
        check(rate.compareTo(new BigDecimal("5.20")) == 0, "comma rate parsing");
        check(MoneyFormatter.parseBrlPerUsd("5.20").compareTo(rate) == 0,
                "dot rate parsing");
        check("5,2".equals(MoneyFormatter.rateForCsv(rate)), "rate audit value");
        check("R$ 1.234,56".equals(MoneyFormatter.brl(1234.56)), "BRL grouping");
        check("USD 237.42".equals(MoneyFormatter.usd(1234.56, rate)), "USD conversion");
        check("USD 1.00".equals(MoneyFormatter.usd(1.0049999999995,
                BigDecimal.ONE)), "conversion must not round twice");
        check("R$ 10,45 | USD 2.09".equals(
                MoneyFormatter.both(10.445, new BigDecimal("5"))), "dual display");
        check(MoneyFormatter.interval(-1, 10, new BigDecimal("5"))
                .equals("R$ -1,00 a R$ 10,00 | USD -0.20 a USD 2.00"),
                "interval and negative value");

        invalid(() -> MoneyFormatter.parseBrlPerUsd(null));
        invalid(() -> MoneyFormatter.parseBrlPerUsd(""));
        invalid(() -> MoneyFormatter.parseBrlPerUsd("0"));
        invalid(() -> MoneyFormatter.parseBrlPerUsd("-5"));
        invalid(() -> MoneyFormatter.parseBrlPerUsd("1.000,00"));
        invalid(() -> MoneyFormatter.usd(10, BigDecimal.ZERO));
        invalid(() -> MoneyFormatter.brl(Double.NaN));
        System.out.println("Money formatter unit checks passed.");
    }

    private static void invalid(Runnable action) {
        try {
            action.run();
            throw new AssertionError("invalid money or rate was accepted");
        } catch (IllegalArgumentException expected) {
            // Expected before a simulation is sent.
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
