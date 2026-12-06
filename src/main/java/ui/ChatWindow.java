package ui;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Cursor;
import java.awt.Component;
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
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Map;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.BorderFactory;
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
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

public class ChatWindow extends JFrame {
	public static final String TEAM_CHAT = "Team Chat";

    // Colors for our dark chat window
    private final Color background = new Color(15, 18, 25);
    private final Color sidebarColor = new Color(21, 26, 36);
    private final Color inputColor = new Color(32, 39, 52);
    private final Color receivedColor = new Color(39, 46, 60);
    private final Color sentColor = new Color(42, 88, 155);
    private final Color accentColor = new Color(94, 164, 255);
    private final Color textColor = new Color(239, 243, 249);
    private final Color mutedColor = new Color(155, 166, 183);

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
    private final CardLayout chatCards = new CardLayout();
    private final JPanel rightCards = new JPanel(chatCards);
    private boolean rebuildingList = false;
    // All chats stay here even when the search hides some of them.
    private final Set<String> knownChats = new LinkedHashSet<>();
    private final JTextField searchField = new JTextField();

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
        setTitle("SonarConnect");
        setSize(1050, 680);
        setMinimumSize(new Dimension(740, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel mainPanel = new JPanel(new BorderLayout());
        mainPanel.setBackground(background);
        setContentPane(mainPanel);

        // Keep the conversation list on the left side
        JPanel sidebar = new JPanel(new BorderLayout(0, 18));
        sidebar.setBackground(sidebarColor);
        sidebar.setBorder(new EmptyBorder(26, 18, 18, 18));
        sidebar.setPreferredSize(new Dimension(322, 0));

        JPanel sidebarHeading = new JPanel();
        sidebarHeading.setOpaque(false);
        sidebarHeading.setLayout(new BoxLayout(sidebarHeading, BoxLayout.Y_AXIS));
        JLabel appName = new JLabel("SONARCONNECT");
        appName.setForeground(accentColor);
        appName.setFont(new Font("Segoe UI", Font.BOLD, 12));
        appName.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel sidebarTitle = new JLabel("Messages");
        sidebarTitle.setForeground(textColor);
        sidebarTitle.setFont(new Font("Segoe UI", Font.BOLD, 26));
        sidebarTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebarHeading.add(appName);
        sidebarHeading.add(Box.createVerticalStrut(8));
        sidebarHeading.add(sidebarTitle);
        // Search only users currently known to the chat client.
        // TODO: When the server supports looking up registered accounts,
        // the controller should request matching accounts from the server.
        searchField.setBackground(inputColor);
        searchField.setForeground(textColor);
        searchField.setCaretColor(accentColor);
        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        searchField.setBorder(new EmptyBorder(12, 12, 12, 12));
        searchField.setToolTipText("Search for a person");
        searchField.putClientProperty("JTextField.placeholderText", "Search people...");
        JPanel topSidebar = new JPanel();
        topSidebar.setOpaque(false);
        topSidebar.setLayout(new BoxLayout(topSidebar, BoxLayout.Y_AXIS));
        sidebarHeading.setAlignmentX(Component.LEFT_ALIGNMENT);
        searchField.setAlignmentX(Component.LEFT_ALIGNMENT);
        searchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        topSidebar.add(sidebarHeading);
        topSidebar.add(Box.createVerticalStrut(18));
        topSidebar.add(searchField);
        sidebar.add(topSidebar, BorderLayout.NORTH);

        conversationList.setBackground(sidebarColor);
        conversationList.setForeground(textColor);
        conversationList.setSelectionBackground(new Color(42, 57, 78));
        conversationList.setSelectionForeground(textColor);
        conversationList.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        conversationList.setFixedCellHeight(82);
        conversationList.setBorder(null);
        addUnreadBadges();

        JScrollPane conversationsScroll = new JScrollPane(conversationList);
        conversationsScroll.setBorder(null);
        conversationsScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        conversationsScroll.setOpaque(false);
        conversationsScroll.getViewport().setBackground(sidebarColor);
        sidebar.add(conversationsScroll, BorderLayout.CENTER);
        mainPanel.add(sidebar, BorderLayout.WEST);

        // Create the chat header, messages and input area
        JPanel chatPanel = new JPanel(new BorderLayout());
        chatPanel.setBackground(background);

        JPanel chatHeader = new JPanel(new BorderLayout());
        chatHeader.setBackground(background);
        chatHeader.setBorder(new EmptyBorder(22, 26, 19, 26));
        chatTitle.setForeground(textColor);
        chatTitle.setFont(new Font("Segoe UI", Font.BOLD, 22));
        chatHeader.add(chatTitle, BorderLayout.WEST);
        chatHeader.setPreferredSize(new Dimension(0, 78));
        chatPanel.add(chatHeader, BorderLayout.NORTH);

        messagesPanel.setLayout(new BoxLayout(messagesPanel, BoxLayout.Y_AXIS));
        messagesPanel.setBackground(background);
        messagesPanel.setBorder(new EmptyBorder(12, 20, 12, 20));
        messageScroll = new JScrollPane(messagesPanel);
        messageScroll.setBorder(null);
        messageScroll.getViewport().setBackground(background);
        messageScroll.getVerticalScrollBar().setUnitIncrement(18);
        chatPanel.add(messageScroll, BorderLayout.CENTER);

        JPanel inputOuter = new JPanel(new BorderLayout());
        inputOuter.setBackground(background);
        inputOuter.setBorder(new EmptyBorder(14, 24, 19, 24));
        JPanel inputPanel = new RoundedPanel(18, inputColor);
        inputPanel.setLayout(new BorderLayout(8, 0));
        inputPanel.setBorder(new EmptyBorder(6, 14, 6, 6));

        messageField.setBackground(inputColor);
        messageField.setForeground(textColor);
        messageField.setCaretColor(accentColor);
        messageField.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        messageField.setBorder(new EmptyBorder(9, 4, 9, 4));
        messageField.setToolTipText("Type your message here");

        sendButton.setText("Send ➤");
        sendButton.setFont(new Font("Segoe UI", Font.BOLD, 14));
        sendButton.setBackground(accentColor);
        sendButton.setForeground(new Color(12, 25, 43));
        sendButton.setFocusPainted(false);
        sendButton.setBorderPainted(false);
        sendButton.setOpaque(true);
        sendButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        sendButton.setBorder(new EmptyBorder(10, 18, 10, 18));
        sendButton.setPreferredSize(new Dimension(104, 42));

        inputPanel.add(messageField, BorderLayout.CENTER);
        inputPanel.add(sendButton, BorderLayout.EAST);
        inputOuter.add(inputPanel, BorderLayout.CENTER);
        chatPanel.add(inputOuter, BorderLayout.SOUTH);
        // Keep the entire right side blank until a conversation is selected
        JPanel blankChat = new JPanel();
        blankChat.setBackground(background);
        rightCards.add(blankChat, "blank");
        rightCards.add(chatPanel, "chat");
        mainPanel.add(rightCards, BorderLayout.CENTER);

        // Show the real connection status at the bottom of the sidebar
        statusLabel.setForeground(mutedColor);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        JPanel sidebarFooter = new JPanel(new BorderLayout(0, 7));
        sidebarFooter.setOpaque(false);
        sidebarFooter.add(statusLabel, BorderLayout.SOUTH);
        sidebar.add(sidebarFooter, BorderLayout.SOUTH);

        // Open the messages for the selected conversation
        conversationList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !rebuildingList) {
                showChat(conversationList.getSelectedValue());
                updateSendButton();
                reportReads();
            }
        });

        // Search filters known people without changing their chat history.
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { filterChats(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { filterChats(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { filterChats(); }
        });

        // Team Chat is a real group conversation, not a demo account.
        knownChats.add(TEAM_CHAT);
        rebuildConversations(null);
        updateSendButton();
        showChat(null);
    }

    // Small rounded container used for the message input
    private static class RoundedPanel extends JPanel {
        private final int arc;
        private final Color fill;

        RoundedPanel(int arc, Color fill) {
            this.arc = arc;
            this.fill = fill;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D pen = (Graphics2D) graphics.create();
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            pen.setColor(fill);
            pen.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            pen.dispose();
            super.paintComponent(graphics);
        }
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
        String chat = conversationList.getSelectedValue();
        return chat;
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
        setTitle("SonarConnect — " + username);
        knownChats.remove(username);
        rebuildConversations(conversationList.getSelectedValue());
    }

    // Display people the server says are connected.
    // TODO: Search all registered accounts when the server adds an account lookup API.
    public void setConnectedUsers(List<String> usernames) {
        knownChats.add(TEAM_CHAT);
        if (usernames != null) {
            for (String username : usernames) {
                if (username != null && !username.isBlank() && !username.equals(myUsername)) {
                    knownChats.add(username);
                }
            }
        }
        rebuildConversations(conversationList.getSelectedValue());
    }

    // Open a conversation for a real user when the server provides the username.
    public void addConversation(String username) {
        if (username == null || username.isBlank() || username.equals(myUsername)) {
            return;
        }
        knownChats.add(username);
        rebuildConversations(conversationList.getSelectedValue());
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
        // Move the latest conversation to the top of the sidebar.
        rebuildConversations(conversationList.getSelectedValue());
        if (selected) {
            // Nimai: Start the pop-in only when a new bubble appears in the open chat.
            line.popStart = System.nanoTime();
            lastPopStart = line.popStart;
            popTimer.start();
            showChat(chat);
        }
    }

    // Refresh the list whenever someone types in the search box.
    private void filterChats() {
        rebuildConversations(conversationList.getSelectedValue());
    }

    private Set<String> currentConversations() {
        Set<String> chats = new LinkedHashSet<>(knownChats);
        chats.addAll(chatHistory.keySet());
        chats.add(TEAM_CHAT);
        return chats;
    }

    private Instant latestTime(String chat) {
        List<ChatLine> messages = chatHistory.get(chat);
        return messages == null || messages.isEmpty()
                ? Instant.EPOCH : messages.get(messages.size() - 1).time;
    }

    private void rebuildConversations(String selected) {
        rebuildConversations(selected, currentConversations());
    }

    // Sort newest conversations first, then filter by the search text.
    private void rebuildConversations(String selected, Set<String> chats) {
        chats.remove(myUsername);
        List<String> sorted = new ArrayList<>(chats);
        sorted.sort(Comparator.comparing(this::latestTime).reversed()
                .thenComparing(String::compareToIgnoreCase));
        String search = searchField.getText().trim().toLowerCase(java.util.Locale.ROOT);
        if (!search.isEmpty()) {
            sorted.removeIf(chat -> !chat.toLowerCase(java.util.Locale.ROOT).contains(search));
        }
        rebuildingList = true;
        try {
            conversationModel.clear();
            for (String chat : sorted) conversationModel.addElement(chat);
            if (selected != null && conversationModel.contains(selected)) {
                conversationList.setSelectedValue(selected, false);
            } else {
                conversationList.clearSelection();
                showChat(null);
            }
        } finally {
            rebuildingList = false;
        }
        conversationList.repaint();
        updateSendButton();
    }

    // Each chat row shows a name, its last message and message time
    private void addUnreadBadges() {
        conversationList.setCellRenderer((list, chat, index, selected, focused) -> {
            JPanel row = new JPanel(new BorderLayout(12, 0));
            row.setOpaque(true);
            row.setBackground(selected ? new Color(42, 57, 78) : sidebarColor);
            row.setBorder(new EmptyBorder(11, 10, 11, 10));

            JLabel avatar = new JLabel(chat.equals(TEAM_CHAT) ? "#" :
                    chat.substring(0, 1).toUpperCase(), SwingConstants.CENTER);
            avatar.setFont(new Font("Segoe UI", Font.BOLD, 17));
            avatar.setForeground(Color.WHITE);
            avatar.setOpaque(true);
            avatar.setBackground(new Color(57, 77, 108));
            avatar.setPreferredSize(new Dimension(43, 43));
            row.add(avatar, BorderLayout.WEST);

            JPanel center = new JPanel(new BorderLayout(0, 4));
            center.setOpaque(false);
            JLabel title = new JLabel(chat);
            title.setForeground(textColor);
            title.setFont(new Font("Segoe UI", Font.BOLD, 14));
            center.add(title, BorderLayout.NORTH);
            List<ChatLine> lines = chatHistory.get(chat);
            String preview = lines == null || lines.isEmpty() ? "No messages yet"
                    : (lines.get(lines.size() - 1).sentByMe ? "You: " : "")
                    + lines.get(lines.size() - 1).text.replace('\n', ' ');
            if (preview.length() > 21) preview = preview.substring(0, 20) + "…";
            JLabel lastMessage = new JLabel(preview);
            lastMessage.setForeground(mutedColor);
            lastMessage.setFont(new Font("Segoe UI", Font.PLAIN, 12));
            center.add(lastMessage, BorderLayout.SOUTH);
            row.add(center, BorderLayout.CENTER);

            JPanel side = new JPanel(new BorderLayout(0, 4));
            side.setOpaque(false);
            Instant last = latestTime(chat);
            JLabel time = new JLabel(last.equals(Instant.EPOCH) ? "" : TIME.format(last));
            time.setForeground(mutedColor);
            time.setFont(new Font("Segoe UI", Font.PLAIN, 10));
            side.add(time, BorderLayout.NORTH);
            int unread = unreadCounts.getOrDefault(chat, 0);
            if (unread > 0) {
                JLabel badge = new JLabel(Integer.toString(unread), SwingConstants.CENTER);
                badge.setForeground(Color.WHITE);
                badge.setOpaque(true);
                badge.setBackground(new Color(210, 66, 86));
                badge.setFont(new Font("Segoe UI", Font.BOLD, 11));
                badge.setPreferredSize(new Dimension(25, 22));
                side.add(badge, BorderLayout.SOUTH);
            }
            row.add(side, BorderLayout.EAST);
            return row;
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
                pen.setColor(line.sentByMe ? sentColor : receivedColor);
                pen.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                super.paint(pen);
            } finally {
                pen.dispose();
            }
        }
    }

    // Draw messages for the selected conversation
    private void showChat(String chat) {
        // On startup the right side stays blank, including the message box.
        chatCards.show(rightCards, chat == null ? "blank" : "chat");
        chatTitle.setText(chat == null ? "" : chat);
        messagesPanel.removeAll();

        // Only show a hint when there are no messages yet
        if (chat != null && chatHistory.getOrDefault(chat, List.of()).isEmpty()) {
            JLabel hint = new JLabel("No messages yet");
            hint.setForeground(mutedColor);
            hint.setFont(new Font("Segoe UI", Font.PLAIN, 15));
            hint.setAlignmentX(Component.CENTER_ALIGNMENT);
            hint.setBorder(new EmptyBorder(35, 0, 0, 0));
            messagesPanel.add(hint);
        }

        if (chat != null) {
            for (ChatLine line : chatHistory.getOrDefault(chat, List.of())) {
                JPanel row = new JPanel(new FlowLayout(
                        line.sentByMe ? FlowLayout.RIGHT : FlowLayout.LEFT, 8, 7));
                row.setOpaque(false);

                JPanel bubble = new MessageBubble(line);
                bubble.setBorder(new EmptyBorder(12, 16, 11, 16));

                JLabel senderLabel = new JLabel(line.sentByMe ? "You" : line.sender);
                senderLabel.setForeground(line.sentByMe ? new Color(216, 235, 255) : accentColor);
                senderLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));

                JTextArea messageText = new JTextArea(line.text);
                messageText.setColumns(24);
                messageText.setLineWrap(true);
                messageText.setWrapStyleWord(true);
                messageText.setEditable(false);
                messageText.setFocusable(false);
                messageText.setForeground(textColor);
                messageText.setOpaque(false);
                messageText.setFont(new Font("Segoe UI", Font.PLAIN, 14));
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
                        ? new Color(255, 165, 165) : mutedColor);
                metadata.setFont(new Font("Segoe UI", Font.PLAIN, 11));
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
        String selected = conversationList.getSelectedValue();
        boolean enabled = connected && selected != null;
        // Let the user type a draft even while offline, but do not send it.
        messageField.setEnabled(selected != null);
        sendButton.setEnabled(enabled);
        sendButton.setBackground(enabled ? accentColor : new Color(79, 88, 104));
    }

    // TODO: Add account search requests when Client/Server supports them.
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
