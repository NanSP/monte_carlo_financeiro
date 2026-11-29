package br.uneb.montecarlo.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.ObjectOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import br.uneb.montecarlo.coordinator.JobCoordinator;
import br.uneb.montecarlo.coordinator.JobSnapshot;

/** Streams immutable snapshots over TCP without polling the coordinator. */
public final class ProgressTcpServer implements AutoCloseable {
    private final JobCoordinator coordinator;
    private final ServerSocket listener;
    private final ThreadPoolExecutor clients;
    private final Set<Socket> openSockets = ConcurrentHashMap.newKeySet();
    private final Thread acceptor;
    private volatile boolean closed;

    public ProgressTcpServer(JobCoordinator coordinator, int port, int maxClients) throws IOException {
        if (maxClients <= 0) throw new IllegalArgumentException("maxClients must be positive");
        this.coordinator = java.util.Objects.requireNonNull(coordinator, "coordinator");
        listener = new ServerSocket(port);
        clients = new ThreadPoolExecutor(maxClients, maxClients, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(maxClients), new ThreadPoolExecutor.AbortPolicy());
        acceptor = new Thread(this::acceptLoop, "progress-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    public int port() {
        return listener.getLocalPort();
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                Socket socket = listener.accept();
                openSockets.add(socket);
                try {
                    clients.execute(() -> serve(socket));
                } catch (RejectedExecutionException full) {
                    openSockets.remove(socket);
                    socket.close();
                }
            } catch (IOException e) {
                if (!closed) System.err.println("TCP accept failed: " + e);
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            socket.setSoTimeout(10_000);
            BufferedReader request = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String line = request.readLine();
            if (line == null || !line.startsWith("WATCH ")) return;
            UUID id = UUID.fromString(line.substring(6).trim());
            JobSnapshot current = coordinator.snapshot(id);
            try (ObjectOutputStream output = new ObjectOutputStream(socket.getOutputStream())) {
                socket.setSoTimeout(0);
                while (true) {
                    output.writeObject(current);
                    output.flush();
                    if (current.status().isTerminal()) break;
                    current = coordinator.awaitChange(id, current, 30, TimeUnit.SECONDS);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException | java.util.NoSuchElementException e) {
            // A disconnected or invalid client does not affect other clients.
        } finally {
            openSockets.remove(socket);
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            listener.close();
        } catch (IOException ignored) {
        }
        for (Socket socket : openSockets) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        clients.shutdownNow();
        acceptor.interrupt();
    }
}
