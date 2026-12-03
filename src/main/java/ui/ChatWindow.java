package ui;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.BiConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

public class ChatWindow extends JFrame {
	public static final String TEAM_CHAT = "Team Chat";

    // Colors for our dark chat window
    private final Color background = new Color(10, 10, 10);
    private final Color messageColor = new Color(49, 49, 49);
    private final Color textColor = new Color(235, 235, 235);

    // List starts empty until we get real users from the server
    private final DefaultListModel<String> conversationModel = new DefaultListModel<>();
    private final JList<String> conversationList = new JList<>(conversationModel);

    // Components used to display and send messages
    private final JPanel messagesPanel = new JPanel();
    private final JTextField messageField = new JTextField();
    private final JButton sendButton = new JButton("➤");
    private final JLabel chatTitle = new JLabel("Select a chat");
    private final JLabel statusLabel = new JLabel("Not connected");
    private final JScrollPane messageScroll;

    // Keep messages separate for each conversation while the app is open
    private final Map<String, List<ChatLine>> chatHistory = new HashMap<>();

    // Nimai: Keep an unread count for each conversation while the window is open.
    private final Map<String, Integer> unreadCounts = new HashMap<>();
    private static final long POP_DURATION = 150_000_000L;
    private long lastPopStart;
    private final Timer popTimer = new Timer(16, event -> {
        messagesPanel.repaint();
        if (System.nanoTime() - lastPopStart >= POP_DURATION) {
            ((Timer) event.getSource()).stop();
        }
    });

    // The controller registers the Send button and handles its clicks
    private boolean connected = false;
    private String myUsername;

    // Store the message and whether it was sent by us
    // Nimai: Added timestamps and delivery state to message bubbles.
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("h:mm a").withZone(ZoneId.systemDefault());
    private final Map<String, ChatLine> outgoing = new HashMap<>();
    private BiConsumer<String, String> receiptHandler;

    private static class ChatLine {
        final String sender;
        final String text;
        final boolean sentByMe;
        Instant time = Instant.now();
        String status = "";
        String receiptId;
        boolean seen;
        long popStart;

        ChatLine(String sender, String text, boolean sentByMe) {
            this.sender = sender;
            this.text = text;
            this.sentByMe = sentByMe;
        }
    }

    public ChatWindow() {

        // Set up the main window
        setTitle("Ravens Chat");
        setSize(900, 550);
        setMinimumSize(new Dimension(650, 400));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel mainPanel = new JPanel(new BorderLayout(20, 12));
        mainPanel.setBackground(background);
        mainPanel.setBorder(new EmptyBorder(20, 20, 20, 20));
        setContentPane(mainPanel);

        // Left side for conversations
        JPanel sidebar = new JPanel(new BorderLayout(0, 15));
        sidebar.setBackground(background);
        sidebar.setPreferredSize(new Dimension(260, 0));

        JLabel sidebarTitle = new JLabel("Chats");
        sidebarTitle.setForeground(textColor);
        // Nimai: Made the Chats heading easier to see.
        sidebarTitle.setFont(new Font("Arial", Font.BOLD, 28));
        sidebar.add(sidebarTitle, BorderLayout.NORTH);

        conversationList.setBackground(background);
        conversationList.setForeground(textColor);
        conversationList.setSelectionBackground(messageColor);
        conversationList.setSelectionForeground(Color.WHITE);
        conversationList.setFont(new Font("Arial", Font.BOLD, 15));
        conversationList.setFixedCellHeight(65);
        addUnreadBadges();

        JScrollPane conversationsScroll = new JScrollPane(conversationList);
        conversationsScroll.setBorder(null);
        sidebar.add(conversationsScroll, BorderLayout.CENTER);
        mainPanel.add(sidebar, BorderLayout.WEST);

        // Right side for the selected chat
        JPanel chatPanel = new JPanel(new BorderLayout(0, 20));
        chatPanel.setBackground(background);

        chatTitle.setForeground(textColor);
        chatTitle.setFont(new Font("Arial", Font.BOLD, 17));
        chatPanel.add(chatTitle, BorderLayout.NORTH);

        messagesPanel.setLayout(new BoxLayout(messagesPanel, BoxLayout.Y_AXIS));
        messagesPanel.setBackground(background);

        messageScroll = new JScrollPane(messagesPanel);
        messageScroll.setBorder(null);
        messageScroll.getViewport().setBackground(background);
        chatPanel.add(messageScroll, BorderLayout.CENTER);

        // Bottom input field and Send button
        JPanel inputPanel = new JPanel(new BorderLayout(5, 0));
        inputPanel.setBackground(background);

        messageField.setBackground(messageColor);
        messageField.setForeground(textColor);
        messageField.setCaretColor(Color.WHITE);
        messageField.setFont(new Font("Arial", Font.PLAIN, 14));
        messageField.setBorder(new EmptyBorder(12, 12, 12, 12));

        sendButton.setBackground(messageColor);
        sendButton.setForeground(textColor);
        sendButton.setFocusPainted(false);
        sendButton.setBorder(new EmptyBorder(10, 14, 10, 14));

        inputPanel.add(messageField, BorderLayout.CENTER);
        inputPanel.add(sendButton, BorderLayout.EAST);
        chatPanel.add(inputPanel, BorderLayout.SOUTH);
        mainPanel.add(chatPanel, BorderLayout.CENTER);

        // Status shows the connection and assigned username
        statusLabel.setForeground(Color.LIGHT_GRAY);
        statusLabel.setFont(new Font("Arial", Font.PLAIN, 12));
        mainPanel.add(statusLabel, BorderLayout.SOUTH);

        // Change the messages when a different chat is selected
        conversationList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showChat(conversationList.getSelectedValue());
                updateSendButton();
                reportReads();
            }
        });

        // The controller will register the Send button and Enter key
        updateSendButton();
    }

    // Give the controller the actual Send button to register
    public JButton getSendButton() {
        return sendButton;
    }

    // Pressing Enter should do the same thing as clicking Send
    public void registerEnterAction(ActionListener listener) {
        messageField.setActionCommand("SEND");
        messageField.addActionListener(listener);
    }

    // Read the conversation selected in the list
    public String getSelectedRecipient() {
        return conversationList.getSelectedValue();
    }

    // Read the message that was typed
    public String getMessageText() {
        return messageField.getText().trim();
    }

    // Update the connection status shown at the bottom
    public void setConnectionStatus(String status, boolean isConnected) {
        connected = isConnected;
        statusLabel.setText(status);
        updateSendButton();
    }

    // This username comes from the server after connecting
    public void setMyUsername(String username) {
        myUsername = username;
        setTitle("Ravens Chat — " + username);
		conversationModel.removeElement(username);
    }

    // TODO: server.ClientHandler has an active list but it doesn't send that list
    // to the clients yet. Call this method once that server feature is ready.
    public void setConnectedUsers(List<String> usernames) {
        String selected = conversationList.getSelectedValue();
        conversationModel.clear();
		conversationModel.addElement(TEAM_CHAT);

        for (String username : usernames) {
            if (username != null && !username.isBlank()
                    && !username.equals(myUsername)
                    && !conversationModel.contains(username)) {
                conversationModel.addElement(username);
            }
        }

        // Nimai: Keep unread chats visible even if their sender disconnects.
        for (String chat : unreadCounts.keySet()) {
            if (!conversationModel.contains(chat)) conversationModel.addElement(chat);
        }

		if (selected != null && conversationModel.contains(selected)) {
            conversationList.setSelectedValue(selected, true);
        } else {
			conversationList.setSelectedValue(TEAM_CHAT, true);
        }
        updateSendButton();
    }

    // Add a real conversation when a message arrives from that user
    public void addConversation(String username) {
        if (username == null || username.isBlank() || username.equals(myUsername)) {
            return;
        }
        if (!conversationModel.contains(username)) {
            conversationModel.addElement(username);
        }
    }

    // Called by the controller after the message was written to the socket
    public void addSentMessage(String recipient, String text) {
        saveMessage(recipient, new ChatLine(myUsername, text, true));
    }

    // Called by the controller when a message arrives from the server
    public void addReceivedMessage(String sender, String text) {
        addConversation(sender);
        saveMessage(sender, new ChatLine(sender, text, false));
    }

	public void addRoomMessage(String sender, String text, boolean sentByMe) {
		saveMessage(TEAM_CHAT, new ChatLine(sender, text, sentByMe));
	}

    void addPending(String id, String chat, String text) {
        ChatLine line = new ChatLine("", text, true);
        line.status = "Sending…";
        outgoing.put(id, line);
        saveMessage(chat, line);
    }

    void updateMessage(String id, Instant time, String status) {
        ChatLine line = outgoing.get(id);
        if (line == null) return;
        if (time != null) line.time = time;
        line.status = status;
        if ("Read".equals(status) || "Not sent".equals(status)) outgoing.remove(id);
        showChat(conversationList.getSelectedValue());
    }

    void failPendingMessages() {
        for (String id : List.copyOf(outgoing.keySet())) {
            if ("Sending…".equals(outgoing.get(id).status)) updateMessage(id, null, "Not sent");
        }
        outgoing.clear();
    }

    void addIncoming(String id, String sender, String text, Instant time, boolean room) {
        ChatLine line = new ChatLine(sender, text, false);
        line.time = time;
        line.receiptId = room ? null : id;
        if (!room) addConversation(sender);
        saveMessage(room ? TEAM_CHAT : sender, line);
        reportReads();
    }

    void setReceiptHandler(BiConsumer<String, String> handler) {
        receiptHandler = handler;
        addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent event) {
                reportReads();
            }
        });
    }

    // Nimai: Reports a direct message as read when its conversation is active.
    private void reportReads() {
        String chat = conversationList.getSelectedValue();
        if (!isFocused() || chat == null) return;
        if (unreadCounts.remove(chat) != null) conversationList.repaint();
        if (receiptHandler == null) return;
        for (ChatLine line : chatHistory.getOrDefault(chat, List.of())) {
            if (line.receiptId != null && !line.seen) {
                line.seen = true;
                receiptHandler.accept(line.sender, line.receiptId);
            }
        }
    }

    // Save a message in the right conversation
    private void saveMessage(String chat, ChatLine line) {
        chatHistory.computeIfAbsent(chat, name -> new ArrayList<>()).add(line);
        boolean selected = chat.equals(conversationList.getSelectedValue());
        if (!line.sentByMe && (!selected || !isFocused())) {
            unreadCounts.merge(chat, 1, Integer::sum);
            conversationList.repaint();
        }
        if (selected) {
            // Nimai: Start the pop-in only when a new bubble appears in the open chat.
            line.popStart = System.nanoTime();
            lastPopStart = line.popStart;
            popTimer.start();
            showChat(chat);
        }
    }

    // Nimai: Draw a red unread count on the right side of each chat row.
    private void addUnreadBadges() {
        DefaultListCellRenderer nameRenderer = new DefaultListCellRenderer();
        JPanel chatRow = new JPanel(new BorderLayout(8, 0));
        chatRow.setBorder(new EmptyBorder(0, 0, 0, 8));
        JLabel badge = new JLabel("", JLabel.CENTER) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D pen = (Graphics2D) graphics.create();
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setColor(new Color(190, 35, 55));
                pen.fillRoundRect(0, (getHeight() - 24) / 2, getWidth(), 24, 24, 24);
                pen.dispose();
                super.paintComponent(graphics);
            }
        };
        badge.setForeground(Color.WHITE);
        badge.setFont(conversationList.getFont().deriveFont(12f));
        chatRow.add(nameRenderer, BorderLayout.CENTER);
        chatRow.add(badge, BorderLayout.EAST);
        conversationList.setCellRenderer((list, chat, index, selected, focused) -> {
            JLabel name = (JLabel) nameRenderer.getListCellRendererComponent(
                    list, chat, index, selected, focused);
            int count = unreadCounts.getOrDefault(chat, 0);
            badge.setText(Integer.toString(count));
            badge.setVisible(count > 0);
            badge.setPreferredSize(new Dimension(Math.max(24,
                    badge.getFontMetrics(badge.getFont()).stringWidth(badge.getText()) + 12), 24));
            chatRow.setBackground(name.getBackground());
            return chatRow;
        });
    }

    // Nimai: Paint rounded bubbles and ease new messages into view.
    private class MessageBubble extends JPanel {
        private final ChatLine line;

        MessageBubble(ChatLine line) {
            super(new BorderLayout(0, 4));
            this.line = line;
            setOpaque(false);
        }

        @Override
        public void paint(Graphics graphics) {
            Graphics2D pen = (Graphics2D) graphics.create();
            try {
                double progress = line.popStart == 0 ? 1
                        : Math.min(1, (System.nanoTime() - line.popStart) / (double) POP_DURATION);
                if (progress < 1) {
                    double eased = 1 - (1 - progress) * (1 - progress);
                    double scale = 0.94 + 0.06 * eased;
                    pen.setComposite(AlphaComposite.SrcOver.derive((float) (0.55 + 0.45 * eased)));
                    pen.translate(getWidth() * (1 - scale) / 2, getHeight() * (1 - scale) / 2);
                    pen.scale(scale, scale);
                }
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setColor(messageColor);
                pen.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                super.paint(pen);
            } finally {
                pen.dispose();
            }
        }
    }

    // Draw messages for the selected conversation
    private void showChat(String chat) {
        chatTitle.setText(chat == null ? "Select a chat" : chat);
        messagesPanel.removeAll();

        if (chat != null) {
            for (ChatLine line : chatHistory.getOrDefault(chat, List.of())) {
                JPanel row = new JPanel(new FlowLayout(
                        line.sentByMe ? FlowLayout.RIGHT : FlowLayout.LEFT, 6, 5));
                row.setBackground(background);

                JPanel bubble = new MessageBubble(line);
                bubble.setBorder(new EmptyBorder(10, 12, 10, 12));

                JLabel senderLabel = new JLabel(line.sentByMe ? "You" : line.sender);
                senderLabel.setForeground(Color.LIGHT_GRAY);
                senderLabel.setFont(new Font("Arial", Font.BOLD, 11));

                JTextArea messageText = new JTextArea(line.text);
                messageText.setColumns(28);
                messageText.setLineWrap(true);
                messageText.setWrapStyleWord(true);
                messageText.setEditable(false);
                messageText.setFocusable(false);
                messageText.setForeground(textColor);
                messageText.setOpaque(false);
                messageText.setFont(new Font("Arial", Font.PLAIN, 13));
                messageText.setBorder(null);

                bubble.add(senderLabel, BorderLayout.NORTH);
                bubble.add(messageText, BorderLayout.CENTER);
                // Nimai: Shows the sent time, failure status, or read receipt under each message.
                String detail = switch (line.status) {
                    case "" -> TIME.format(line.time);
                    case "Read" -> TIME.format(line.time) + " · Read";
                    default -> line.status;
                };
                JLabel metadata = new JLabel(detail);
                metadata.setForeground("Not sent".equals(line.status)
                        ? new Color(255, 165, 165) : Color.LIGHT_GRAY);
                metadata.setFont(new Font("Arial", Font.PLAIN, 11));
                bubble.add(metadata, BorderLayout.SOUTH);
                row.add(bubble);
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE,
                        bubble.getPreferredSize().height + 10));
                messagesPanel.add(row);
            }
        }

        messagesPanel.revalidate();
        messagesPanel.repaint();
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = messageScroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    // Clear input after the controller reports the socket write succeeded
    public void clearMessageIfUnchanged(String text) {
        if (messageField.getText().trim().equals(text)) {
            messageField.setText("");
        }
    }

    // Keep sending disabled until connected and a conversation is selected
    private void updateSendButton() {
        boolean enabled = connected && conversationList.getSelectedValue() != null;
        messageField.setEnabled(enabled);
        sendButton.setEnabled(enabled);
    }

    // TODO: Group chats
    // TODO: Chat history here is temporary until DatabaseManager is implemented

    public static void main(String[] args) {
        Controller.launch(args);
    }

    // Nimai: Opens chat with the username from the successful login.
    static void openChat(String[] args, String accountUsername) {
        SwingUtilities.invokeLater(() -> {
            ChatWindow window = new ChatWindow();
            String host = args.length > 0 ? args[0] : "localhost";
            int port = args.length > 1 ? Integer.parseInt(args[1]) : 5001;
            Controller controller = new Controller(window);

            window.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    controller.disconnect();
                }
            });

            window.setVisible(true);
            window.setConnectionStatus("Connecting to " + host + ":" + port, false);
			controller.connect(host, port, accountUsername);
        });
    }
}
