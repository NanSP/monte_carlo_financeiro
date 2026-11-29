package br.uneb.montecarlo.client;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import br.uneb.montecarlo.coordinator.JobSnapshot;

/** One TCP subscription per job. Returns the terminal snapshot. */
public final class ProgressClient {
    private ProgressClient() {
    }

    public static JobSnapshot watch(String host, int port, UUID id, Consumer<JobSnapshot> onSnapshot)
            throws IOException {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(onSnapshot, "onSnapshot");
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5_000);
            socket.setSoTimeout(35_000);
            BufferedWriter request = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.US_ASCII));
            request.write("WATCH " + id + "\n");
            request.flush();
            try (ObjectInputStream input = new ObjectInputStream(socket.getInputStream())) {
                while (true) {
                    Object value;
                    try {
                        value = input.readObject();
                    } catch (ClassNotFoundException e) {
                        throw new IOException("unknown snapshot type", e);
                    }
                    if (!(value instanceof JobSnapshot snapshot) || !id.equals(snapshot.id())) {
                        throw new IOException("invalid snapshot");
                    }
                    onSnapshot.accept(snapshot);
                    if (snapshot.status().isTerminal()) return snapshot;
                }
            }
        }
    }
}
