package br.uneb.montecarlo.ui;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.rmi.ConnectIOException;
import java.rmi.NotBoundException;

/** Turns common transport failures into actionable desktop messages. */
public final class UiErrors {
    private UiErrors() { }

    public static String message(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnknownHostException) {
                return "Servidor não encontrado. Confira o endereço informado.";
            }
            if (cause instanceof SocketTimeoutException) {
                return "O servidor não respondeu a tempo. Verifique a conexão e tente novamente.";
            }
            if (cause instanceof NotBoundException) {
                return "O serviço de simulação não está registrado nessa porta RMI. Inicie o servidor e tente novamente.";
            }
            if (cause instanceof ConnectException || cause instanceof ConnectIOException
                    || cause instanceof java.rmi.ConnectException) {
                return "Não foi possível conectar ao servidor. Confira o endereço, a porta e se ele está ativo.";
            }
            if (cause instanceof IllegalArgumentException && cause.getMessage() != null) {
                return cause.getMessage();
            }
        }
        String detail = failure == null ? null : failure.getMessage();
        return detail == null || detail.isBlank() ? "Ocorreu uma falha inesperada. Tente novamente."
                : detail;
    }
}
