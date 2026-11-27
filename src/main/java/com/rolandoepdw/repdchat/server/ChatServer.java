package com.rolandoepdw.repdchat.server;

import com.rolandoepdw.repdchat.protocol.ChatMessage;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Concurrent chat server: one ServerSocket, one thread per client, and
 * broadcast of every message received.
 */
public final class ChatServer implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ChatServer.class.getName());

    private final ServerSocket serverSocket;
    private final CopyOnWriteArrayList<ClientHandler> clients = new CopyOnWriteArrayList<>();
    private final Thread acceptThread;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private volatile boolean running = true;

    /**
     * Binds the port on construction. Use 0 to let the system assign an
     * ephemeral port (useful in tests).
     */
    public ChatServer(int port) throws IOException {
        this.serverSocket = new ServerSocket(port);
        this.acceptThread = new Thread(this::acceptLoop, "repd-chat-accept");
        this.acceptThread.setDaemon(true);
    }

    public void start() {
        if (started.compareAndSet(false, true)) {
            acceptThread.start();
        }
    }

    /** The actual port it is listening on (useful with ephemeral port 0). */
    public int getPort() {
        return serverSocket.getLocalPort();
    }

    public boolean isRunning() {
        return running && !serverSocket.isClosed();
    }

    public int clientCount() {
        return clients.size();
    }

    /** Waits for the accept thread to finish. */
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        acceptThread.join(unit.toMillis(timeout));
        return !acceptThread.isAlive();
    }

    private void acceptLoop() {
        while (running && !serverSocket.isClosed()) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                ClientHandler handler = new ClientHandler(socket, this);
                clients.add(handler);
                handler.start();
                broadcast(ChatMessage.system("Client connected: " + socket.getRemoteSocketAddress()));
                LOG.fine(() -> "Client connected: " + socket.getRemoteSocketAddress());
            } catch (SocketException e) {
                if (running) {
                    LOG.log(Level.WARNING, "Server socket closed while accepting", e);
                }
            } catch (IOException e) {
                if (running) {
                    LOG.log(Level.SEVERE, "Error accepting client", e);
                }
            }
        }
    }

    /** Sends a message to all connected clients. */
    public void broadcast(ChatMessage message) {
        for (ClientHandler handler : clients) {
            if (!handler.isActive()) {
                clients.remove(handler);
                continue;
            }
            try {
                handler.send(message);
            } catch (IOException e) {
                LOG.fine(() -> "Dropping disconnected client: " + handler.getName());
                clients.remove(handler);
                handler.close();
            }
        }
    }

    private void remove(ClientHandler handler) {
        clients.remove(handler);
    }

    /** Clean, idempotent shutdown: stops accepting and closes every socket. */
    @Override
    public void close() {
        running = false;
        try {
            serverSocket.close();
        } catch (IOException e) {
            LOG.log(Level.FINE, "While closing the ServerSocket", e);
        }
        for (ClientHandler handler : clients) {
            handler.close();
        }
        clients.clear();
        try {
            acceptThread.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class ClientHandler extends Thread {

        private final Socket socket;
        private final ChatServer server;
        private final ObjectInputStream in;
        private final ObjectOutputStream out;
        private final Object writeLock = new Object();
        private volatile boolean active = true;

        ClientHandler(Socket socket, ChatServer server) throws IOException {
            super("repd-chat-client-" + socket.getRemoteSocketAddress());
            setDaemon(true);
            this.socket = socket;
            this.server = server;
            // The client creates the ObjectOutputStream first; here the
            // ObjectInputStream comes first to avoid a handshake deadlock.
            this.in = new ObjectInputStream(socket.getInputStream());
            this.out = new ObjectOutputStream(socket.getOutputStream());
        }

        boolean isActive() {
            return active;
        }

        void send(ChatMessage message) throws IOException {
            synchronized (writeLock) {
                out.writeObject(message);
                out.flush();
            }
        }

        @Override
        public void run() {
            try {
                while (active) {
                    Object obj = in.readObject();
                    if (obj instanceof ChatMessage message) {
                        server.broadcast(message);
                    } else {
                        LOG.warning(() -> "Ignored object: " + obj);
                    }
                }
            } catch (EOFException | SocketException e) {
                LOG.fine(() -> "Client disconnected: " + getName());
            } catch (IOException | ClassNotFoundException e) {
                if (active) {
                    LOG.log(Level.WARNING, "Error reading from " + getName(), e);
                }
            } finally {
                active = false;
                close();
                server.remove(this);
            }
        }

        void close() {
            active = false;
            try {
                socket.close();
            } catch (IOException e) {
                LOG.log(Level.FINE, "While closing the client socket", e);
            }
        }
    }
}
