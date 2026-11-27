package com.rolandoepdw.repdchat;

import com.rolandoepdw.repdchat.server.ChatServer;
import com.rolandoepdw.repdchat.ui.ChatFrame;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;
import javax.swing.SwingUtilities;

/** Entry point: `server [port]` or `client [host] [port] [nick]`. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            printUsage();
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "server" -> runServer(args);
            case "client" -> runClient(args);
            default -> printUsage();
        }
    }

    private static void runServer(String[] args) throws IOException {
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 1234;
        ChatServer server = new ChatServer(port);
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "repd-chat-shutdown"));
        System.out.println("REPD Chat server listening on port " + server.getPort());
        System.out.println("Type 'quit' and press Enter to stop it (or Ctrl+C).");
        try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.trim().equalsIgnoreCase("quit")) {
                    break;
                }
            }
        }
        server.close();
        System.out.println("Server stopped.");
    }

    private static void runClient(String[] args) {
        String host = args.length > 1 ? args[1] : "localhost";
        int port = args.length > 2 ? Integer.parseInt(args[2]) : 1234;
        String nick = args.length > 3 ? args[3] : "Rolando";
        SwingUtilities.invokeLater(() -> new ChatFrame(host, port, nick).setVisible(true));
    }

    private static void printUsage() {
        System.out.println("Usage:");
        System.out.println("  server [port]                      (default 1234)");
        System.out.println("  client [host] [port] [nick]        (default localhost 1234 Rolando)");
    }
}
