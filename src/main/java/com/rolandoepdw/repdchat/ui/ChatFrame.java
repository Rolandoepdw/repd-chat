package com.rolandoepdw.repdchat.ui;

import com.rolandoepdw.repdchat.client.ChatClient;
import com.rolandoepdw.repdchat.protocol.ChatMessage;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** Swing chat window. All UI updates happen on the EDT. */
public final class ChatFrame extends JFrame {

    private final JTextField hostField = new JTextField("localhost", 12);
    private final JTextField portField = new JTextField("1234", 6);
    private final JTextField nickField = new JTextField("Rolando", 10);
    private final JTextArea messages = new JTextArea(16, 46);
    private final JTextField input = new JTextField();
    private final JButton connectButton = new JButton("Connect");
    private final JButton disconnectButton = new JButton("Disconnect");
    private final JButton reconnectButton = new JButton("Reconnect");
    private final JButton sendButton = new JButton("Send");
    private final JLabel status = new JLabel("Disconnected");

    private volatile ChatClient client;

    public ChatFrame() {
        this("localhost", 1234, "Rolando");
    }

    public ChatFrame(String host, int port, String nickname) {
        super("REPD Chat");
        hostField.setText(host);
        portField.setText(Integer.toString(port));
        nickField.setText(nickname);
        buildUI();
    }

    private void buildUI() {
        JPanel connection = new JPanel(new FlowLayout(FlowLayout.LEFT));
        connection.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        connection.add(new JLabel("Host:"));
        connection.add(hostField);
        connection.add(new JLabel("Port:"));
        connection.add(portField);
        connection.add(new JLabel("Nick:"));
        connection.add(nickField);
        connection.add(connectButton);
        connection.add(reconnectButton);
        connection.add(disconnectButton);

        messages.setEditable(false);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);

        JPanel bottom = new JPanel(new BorderLayout(6, 6));
        bottom.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        bottom.add(input, BorderLayout.CENTER);
        bottom.add(sendButton, BorderLayout.EAST);

        JPanel statusPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        statusPanel.add(status);

        add(connection, BorderLayout.NORTH);
        add(new JScrollPane(messages), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        add(statusPanel, BorderLayout.PAGE_END);

        connectButton.addActionListener(e -> doConnect());
        reconnectButton.addActionListener(e -> doReconnect());
        disconnectButton.addActionListener(e -> doDisconnect());
        sendButton.addActionListener(e -> doSend());
        input.addActionListener(e -> doSend());

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                doDisconnect();
                dispose();
            }
        });

        setConnectedState(false);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        pack();
        setLocationRelativeTo(null);
    }

    private void doConnect() {
        String host = hostField.getText().trim();
        String nick = nickField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Port must be an integer.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (host.isEmpty() || nick.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Host and nickname are required.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        setStatus("Connecting to " + host + ":" + port + "...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                ChatClient old = client;
                if (old != null) {
                    old.close();
                }
                ChatClient c = new ChatClient(m -> SwingUtilities.invokeLater(() -> append(m)), nick);
                c.connect(host, port);
                client = c;
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    setConnectedState(true);
                    setStatus("Connected to " + host + ":" + port + " como " + nick);
                    append(ChatMessage.system("Connected to the server."));
                    input.requestFocusInWindow();
                } catch (Exception e) {
                    setStatus("Connection failed");
                    JOptionPane.showMessageDialog(ChatFrame.this,
                            "Connection failed: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void doReconnect() {
        ChatClient c = client;
        if (c == null) {
            doConnect();
            return;
        }
        setStatus("Reconnecting...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                c.reconnect();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    setConnectedState(true);
                    setStatus("Reconnected");
                    append(ChatMessage.system("Reconnected to the server."));
                } catch (Exception e) {
                    setStatus("Reconnection failed");
                    JOptionPane.showMessageDialog(ChatFrame.this,
                            "Reconnection failed: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void doDisconnect() {
        ChatClient c = client;
        client = null;
        if (c != null) {
            c.close();
        }
        setConnectedState(false);
        setStatus("Disconnected");
    }

    private void doSend() {
        String text = input.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        ChatClient c = client;
        if (c == null || !c.isConnected()) {
            setStatus("Connect before sending");
            return;
        }
        try {
            c.send(text);
            input.setText("");
        } catch (IOException e) {
            setStatus("Send error: " + e.getMessage());
        }
    }

    private void setConnectedState(boolean connected) {
        input.setEnabled(connected);
        sendButton.setEnabled(connected);
        disconnectButton.setEnabled(connected);
        reconnectButton.setEnabled(connected);
        connectButton.setEnabled(!connected);
        hostField.setEnabled(!connected);
        portField.setEnabled(!connected);
        nickField.setEnabled(!connected);
    }

    private void setStatus(String text) {
        status.setText(text);
    }

    /** Must only be called from the EDT. */
    private void append(ChatMessage message) {
        messages.append(message.formatted() + System.lineSeparator());
        messages.setCaretPosition(messages.getDocument().getLength());
    }
}
