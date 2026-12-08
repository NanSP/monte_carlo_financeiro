package br.uneb.montecarlo.ui;

import br.uneb.montecarlo.coordinator.JobStatus;

/** User-facing names for task states. */
public final class UiStatus {
    private UiStatus() { }

    public static String label(JobStatus status) {
        return switch (status) {
            case QUEUED -> "Na fila";
            case RUNNING -> "Em execução";
            case SUCCEEDED -> "Concluída";
            case FAILED -> "Falhou";
            case CANCELLED -> "Cancelada";
        };
    }
}
