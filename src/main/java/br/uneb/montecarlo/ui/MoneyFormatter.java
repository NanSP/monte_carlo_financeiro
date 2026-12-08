package br.uneb.montecarlo.ui;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.Locale;

/** Formats BRL results and converts them using a client supplied BRL-per-USD rate. */
public final class MoneyFormatter {
    private static final Locale BRAZIL = Locale.forLanguageTag("pt-BR");

    private MoneyFormatter() {
    }

    public static BigDecimal parseBrlPerUsd(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Informe a cotação em reais por 1 USD.");
        }
        try {
            BigDecimal rate = new BigDecimal(value.trim().replace(',', '.'));
            if (rate.signum() <= 0) throw new NumberFormatException("nonpositive rate");
            return rate;
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(
                    "Cotação inválida. Use um valor positivo, por exemplo 5,20.", invalid);
        }
    }

    public static String brl(double amount) {
        return "R$ " + number(BigDecimal.valueOf(finite(amount)), BRAZIL);
    }

    public static String usd(double amountBrl, BigDecimal brlPerUsd) {
        BigDecimal rate = positive(brlPerUsd);
        BigDecimal converted = BigDecimal.valueOf(finite(amountBrl))
                .divide(rate, MathContext.DECIMAL128);
        return "USD " + number(converted, Locale.US);
    }

    public static String both(double amountBrl, BigDecimal brlPerUsd) {
        return brl(amountBrl) + " | " + usd(amountBrl, brlPerUsd);
    }

    public static String interval(double lowerBrl, double upperBrl, BigDecimal brlPerUsd) {
        return brl(lowerBrl) + " a " + brl(upperBrl)
                + " | " + usd(lowerBrl, brlPerUsd) + " a " + usd(upperBrl, brlPerUsd);
    }

    public static String rateForCsv(BigDecimal brlPerUsd) {
        return positive(brlPerUsd).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private static String number(BigDecimal value, Locale locale) {
        DecimalFormat format = (DecimalFormat) NumberFormat.getNumberInstance(locale);
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(value);
    }

    private static double finite(double amount) {
        if (!Double.isFinite(amount)) throw new IllegalArgumentException("Valor monetário inválido.");
        return amount;
    }

    private static BigDecimal positive(BigDecimal rate) {
        if (rate == null || rate.signum() <= 0) {
            throw new IllegalArgumentException("Cotação BRL/USD deve ser positiva.");
        }
        return rate;
    }
}
