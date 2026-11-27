package com.rolandoepdw.repdchat.client;

import com.rolandoepdw.repdchat.protocol.ChatMessage;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Swing-independent chat client: it receives messages through a
 * Listener. The UI decides how to publish them (for example with invokeLater).
 */
public final class ChatClient implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ChatClient.class.getName());

    @FunctionalInterface
    public interface Listener {
        void onMessage(ChatMessage message);
    }

    private final Listener listener;
    private final String nickname;
    private final Object writeLock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile Socket socket;
    private volatile ObjectOutputStream out;
    private volatile Thread readerThread;
    private volatile String host;
    private volatile int port;

    public ChatClient(Listener listener, String nickname) {
        this.listener = Objects.requireNonNull(listener, "listener");
        String nick = nickname == null || nickname.isBlank() ? "anonymous" : nickname.trim();
        this.nickname = nick;
    }

    public String getNickname() {
        return nickname;
    }

    public boolean isConnected() {
        Socket s = socket;
        return running.get() && s != null && s.isConnected() && !s.isClosed();
    }

    /** Connects (or reconnects by first closing the previous connection). */
    public synchronized void connect(String host, int port) throws IOException {
        close();
        Socket newSocket = new Socket(host, port);
        try {
            newSocket.setTcpNoDelay(true);
            // Important order: the server creates the ObjectInputStream first.
            ObjectOutputStream newOut = new ObjectOutputStream(newSocket.getOutputStream());
            ObjectInputStream in = new ObjectInputStream(newSocket.getInputStream());
            this.socket = newSocket;
            this.out = newOut;
            this.host = host;
            this.port = port;
            this.running.set(true);
            Thread thread = new Thread(() -> readLoop(in, newSocket), "repd-chat-reader");
            thread.setDaemon(true);
            this.readerThread = thread;
            thread.start();
        } catch (IOException e) {
            try {
                newSocket.close();
            } catch (IOException ignored) {
                // nothing to do
            }
            throw e;
        }
    }

    /** Reconnects using the last host/port. */
    public void reconnect() throws IOException {
        String lastHost = host;
        if (lastHost == null) {
            throw new IllegalStateException("There is no previous connection to reconnect to");
        }
        connect(lastHost, port);
    }

    public void send(String text) throws IOException {
        send(ChatMessage.ofMessage(nickname, text));
    }

    public void send(ChatMessage message) throws IOException {
        ObjectOutputStream output = out;
        if (output == null || !isConnected()) {
            throw new IOException("No connection to the server");
        }
        synchronized (writeLock) {
            output.writeObject(message);
            output.flush();
        }
    }

    private void readLoop(ObjectInputStream in, Socket source) {
        try {
            while (running.get()) {
                Object obj = in.readObject();
                if (obj instanceof ChatMessage message) {
                    try {
                        listener.onMessage(message);
                    } catch (RuntimeException e) {
                        LOG.log(Level.WARNING, "Listener failed to process a message", e);
                    }
                }
            }
        } catch (IOException e) {
            // EOF, a closed socket, or the server shutting down mid-object: normal end.
            LOG.fine(() -> "Connection closed: " + e.getMessage());
        } catch (ClassNotFoundException e) {
            LOG.log(Level.WARNING, "Unknown message class", e);
        } finally {
            // Only clean up if this is still the current connection.
            if (this.socket == source) {
                running.set(false);
                try {
                    listener.onMessage(ChatMessage.system("Disconnected from the server"));
                } catch (RuntimeException e) {
                    LOG.log(Level.FINE, "Listener failed to report disconnection", e);
                }
                close();
            }
        }
    }

    /** Clean, idempotent close. */
    @Override
    public synchronized void close() {
        running.set(false);
        Thread thread = readerThread;
        Socket s = socket;
        ObjectOutputStream output = out;
        this.socket = null;
        this.out = null;
        this.readerThread = null;
        if (output != null) {
            try {
                output.close();
            } catch (IOException e) {
                LOG.log(Level.FINE, "While closing the output stream", e);
            }
        }
        if (s != null) {
            try {
                s.close();
            } catch (IOException e) {
                LOG.log(Level.FINE, "While closing the socket", e);
            }
        }
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(TimeUnit.SECONDS.toMillis(1));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
