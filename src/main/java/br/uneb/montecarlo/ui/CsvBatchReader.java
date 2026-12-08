package br.uneb.montecarlo.ui;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.model.OptionParameters;

/** Reads an Excel-compatible CSV one row at a time without retaining the file. */
public final class CsvBatchReader implements AutoCloseable {
    public record Row(long line, OptionParameters parameters, EngineMode mode, String error) {
        public boolean valid() {
            return error == null;
        }
    }

    private final BufferedReader input;
    private final char separator;
    private final Map<String, Integer> columns;
    private final EngineMode defaultMode;
    private long line;

    public CsvBatchReader(Path path, EngineMode defaultMode) throws IOException {
        this.input = Files.newBufferedReader(path, StandardCharsets.UTF_8);
        this.defaultMode = java.util.Objects.requireNonNull(defaultMode, "defaultMode");
        try {
            String header = input.readLine();
            line++;
            if (header == null) throw new IllegalArgumentException("CSV vazio.");
            if (header.startsWith("\uFEFF")) header = header.substring(1);
            if (header.equalsIgnoreCase("sep=;") || header.equalsIgnoreCase("sep=,")) {
                char declared = header.charAt(4);
                header = input.readLine();
                line++;
                if (header == null) throw new IllegalArgumentException("CSV sem cabeçalho.");
                separator = declared;
            } else {
                separator = header.indexOf(';') >= 0 ? ';' : ',';
            }
            columns = new HashMap<>();
            List<String> names = fields(header, separator);
            for (int i = 0; i < names.size(); i++) {
                String name = canonical(names.get(i));
                if (columns.putIfAbsent(name, i) != null) {
                    throw new IllegalArgumentException("Coluna repetida: " + names.get(i));
                }
            }
            for (String required : List.of("initialPrice", "strikePrice", "annualRiskFreeRate",
                    "annualVolatility", "maturityYears", "trajectories", "seed")) {
                if (!columns.containsKey(required)) {
                    throw new IllegalArgumentException("Coluna obrigatória ausente: " + required);
                }
            }
        } catch (IOException | RuntimeException failure) {
            input.close();
            throw failure;
        }
    }

    public Row next() throws IOException {
        String raw;
        while ((raw = input.readLine()) != null) {
            line++;
            if (raw.isBlank()) continue;
            try {
                List<String> values = fields(raw, separator);
                OptionParameters parameters = new OptionParameters(
                        decimal(value(values, "initialPrice")),
                        decimal(value(values, "strikePrice")),
                        decimal(value(values, "annualRiskFreeRate")),
                        decimal(value(values, "annualVolatility")),
                        decimal(value(values, "maturityYears")),
                        Long.parseLong(value(values, "trajectories")),
                        Long.parseLong(value(values, "seed")));
                EngineMode mode = columns.containsKey("mode")
                        && !value(values, "mode").isBlank()
                        ? EngineMode.valueOf(value(values, "mode").toUpperCase(Locale.ROOT))
                        : defaultMode;
                return new Row(line, parameters, mode, null);
            } catch (RuntimeException invalid) {
                return new Row(line, null, null, invalid.getMessage());
            }
        }
        return null;
    }

    public static long count(Path path, EngineMode defaultMode) throws IOException {
        long count = 0;
        try (CsvBatchReader reader = new CsvBatchReader(path, defaultMode)) {
            while (reader.next() != null) count++;
        }
        return count;
    }

    private String value(List<String> values, String column) {
        int index = columns.get(column);
        if (index >= values.size()) throw new IllegalArgumentException("Linha incompleta: " + column);
        return values.get(index).trim();
    }

    private static double decimal(String text) {
        return Double.parseDouble(text.replace(',', '.'));
    }

    private static String canonical(String name) {
        String clean = Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^a-zA-Z0-9]", "")
                .toLowerCase(Locale.ROOT);
        return switch (clean) {
            case "s0", "precoinicial", "initialprice" -> "initialPrice";
            case "k", "precodeexercicio", "strikeprice" -> "strikePrice";
            case "taxa", "taxaanual", "annualriskfreerate" -> "annualRiskFreeRate";
            case "volatilidade", "volatilidadeanual", "annualvolatility" -> "annualVolatility";
            case "prazo", "prazoanos", "maturityyears" -> "maturityYears";
            case "trajetorias", "trajectories" -> "trajectories";
            case "semente", "seed" -> "seed";
            case "modo", "mode" -> "mode";
            default -> clean;
        };
    }

    private static List<String> fields(String row, char separator) {
        List<String> values = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean closedQuote = false;
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < row.length() && row.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                        closedQuote = true;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == separator) {
                values.add(field.toString());
                field.setLength(0);
                closedQuote = false;
            } else if (c == '"' && field.toString().isBlank() && !closedQuote) {
                field.setLength(0);
                quoted = true;
            } else if (c == '"' || (closedQuote && !Character.isWhitespace(c))) {
                throw new IllegalArgumentException("Aspas inválidas na linha CSV.");
            } else {
                field.append(c);
            }
        }
        if (quoted) throw new IllegalArgumentException("Campo com aspas não fechadas.");
        values.add(field.toString());
        return values;
    }

    @Override
    public void close() throws IOException {
        input.close();
    }
}
