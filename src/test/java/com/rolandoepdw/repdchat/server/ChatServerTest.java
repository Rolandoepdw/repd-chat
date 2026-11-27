package com.rolandoepdw.repdchat.server;

import com.rolandoepdw.repdchat.client.ChatClient;
import com.rolandoepdw.repdchat.protocol.ChatMessage;
import java.io.IOException;
import java.net.ConnectException;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

/** Real integration tests over localhost and an ephemeral port. */
@Timeout(20)
class ChatServerTest {

    private ChatServer server;
    private ChatClient client1;
    private ChatClient client2;

    @BeforeEach
    void startServer() throws IOException {
        server = new ChatServer(0);
        server.start();
    }

    @AfterEach
    void stopAll() {
        if (client1 != null) {
            client1.close();
        }
        if (client2 != null) {
            client2.close();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    void broadcastReachesTwoConnectedClients() throws Exception {
        BlockingQueue<ChatMessage> queue1 = new LinkedBlockingQueue<>();
        BlockingQueue<ChatMessage> queue2 = new LinkedBlockingQueue<>();
        client1 = new ChatClient(queue1::add, "ana");
        client2 = new ChatClient(queue2::add, "bob");

        client1.connect("127.0.0.1", server.getPort());
        client2.connect("127.0.0.1", server.getPort());
        assertTrue(client1.isConnected());
        assertTrue(client2.isConnected());

        client1.send("hello everyone");

        ChatMessage received1 = nextMessage(queue1);
        ChatMessage received2 = nextMessage(queue2);
        assertEquals("hello everyone", received1.getText());
        assertEquals("ana", received1.getUser());
        assertEquals(received1, received2);
    }

    @Test
    void serverShutdownClosesClientsAndRejectsNewConnections() throws Exception {
        BlockingQueue<ChatMessage> queue = new LinkedBlockingQueue<>();
        client1 = new ChatClient(queue::add, "ana");
        client1.connect("127.0.0.1", server.getPort());
        assertTrue(client1.isConnected());

        server.close();

        assertTrue(server.awaitTermination(3, TimeUnit.SECONDS), "Accept thread must terminate");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (client1.isConnected() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertFalse(client1.isConnected(), "Client must disconnect when the server closes");
        int port = server.getPort();
        assertThrows(ConnectException.class, () -> {
            try (Socket discarded = new Socket("127.0.0.1", port)) {
                fail("Should not accept connections after shutdown");
            }
        });
        assertFalse(server.isRunning());
        assertDoesNotThrow(() -> server.close(), "close() must be idempotent");
    }

    @Test
    void disconnectingOneClientDoesNotBreakTheOther() throws Exception {
        BlockingQueue<ChatMessage> queue1 = new LinkedBlockingQueue<>();
        BlockingQueue<ChatMessage> queue2 = new LinkedBlockingQueue<>();
        client1 = new ChatClient(queue1::add, "ana");
        client2 = new ChatClient(queue2::add, "bob");
        client1.connect("127.0.0.1", server.getPort());
        client2.connect("127.0.0.1", server.getPort());

        client1.close();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (server.clientCount() > 1 && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(1, server.clientCount());
        assertFalse(client1.isConnected());

        client2.send("I'm alone now");
        assertEquals("I'm alone now", nextMessage(queue2).getText());
        assertTrue(client2.isConnected());
    }

    private static ChatMessage nextMessage(BlockingQueue<ChatMessage> queue) throws InterruptedException {
        ChatMessage message;
        while ((message = queue.poll(5, TimeUnit.SECONDS)) != null) {
            if (message.getType() == ChatMessage.Type.MESSAGE) {
                return message;
            }
        }
        fail("No user message was received before the timeout");
        return null;
    }
}
