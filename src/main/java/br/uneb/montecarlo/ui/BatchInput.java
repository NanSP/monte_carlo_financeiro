package br.uneb.montecarlo.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/** Checks CSV paths before network work and output creation begin. */
public final class BatchInput {
    private BatchInput() { }

    public static void validatePaths(Path source, Path destination) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destination, "destination");
        if (!Files.isRegularFile(source) || !Files.isReadable(source)) {
            throw new IllegalArgumentException("Selecione um CSV de entrada existente e legível.");
        }
        if (source.toAbsolutePath().normalize().equals(destination.toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("O arquivo de resultados deve ser diferente da entrada.");
        }
        if (Files.exists(destination)) {
            throw new IllegalArgumentException("O arquivo de resultados já existe. Escolha outro nome.");
        }
        Path parent = destination.toAbsolutePath().getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IllegalArgumentException("A pasta de resultados não existe.");
        }
    }
}
