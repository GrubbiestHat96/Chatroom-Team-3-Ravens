package ui;

import java.awt.Color;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.UUID;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.SwingUtilities;

import loginCode.LoginCode;

public class Controller implements ActionListener {

    private final ChatWindow chatWindow;

    // Keep track of buttons by their action names
    private final Map<String, JButton> registeredButtons = new HashMap<>();
    private final LoginGUI gui;
    private final Consumer<String> onLoginSuccess;
	
    public static final String SEND = "SEND";

    // Socket and streams used for talking to Server.java
    private volatile Socket socket;
    private volatile DataOutputStream output;
    private volatile String username;
    private volatile boolean connected;

    // Separate thread for sending so the Swing window does not freeze
    private final ExecutorService sendThread = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "chat-send-thread");
        thread.setDaemon(true);
        return thread;
    });

    private Controller(ChatWindow chatWindow, LoginGUI gui, Consumer<String> onLoginSuccess) {
        this.chatWindow = chatWindow;
        this.gui = gui;
        this.onLoginSuccess = onLoginSuccess;
    }

    public Controller(ChatWindow chatWindow) {
        this(chatWindow, null, null);
        // Register the real Send button and Enter key with this controller
        registerButton(SEND, chatWindow.getSendButton());
        chatWindow.registerEnterAction(this);
        chatWindow.setReceiptHandler(this::sendReceipt);
    }

    public Controller(LoginGUI gui, Consumer<String> onLoginSuccess) {
        this(null, gui, onLoginSuccess);
    }

    static void launch(String[] args) {
        // Nimai: Loads saved accounts before opening the login screen.
        LoginCode.loadUsers();
        SwingUtilities.invokeLater(() ->
                new LoginGUI(user -> ChatWindow.openChat(args, user)).setVisible(true));
    }

    // Register an actual Swing button with an action name
    public void registerButton(String id, JButton button) {
        if (id == null || id.isBlank() || button == null) {
            throw new IllegalArgumentException("Button ID and button are required");
        }
        if (registeredButtons.containsKey(id)) {
            throw new IllegalArgumentException("Button already registered: " + id);
        }
        button.setActionCommand(id);
        button.addActionListener(this);
        registeredButtons.put(id, button);
    }

    // Let another part of the program find a registered button
    public JButton getButton(String id) {
        return registeredButtons.get(id);
    }

    // Return the buttons 
    public Map<String, JButton> getAllButtons() {
        return Collections.unmodifiableMap(registeredButtons);
    }

    // Keep all button clicks in one place, like our team's example
    @Override
    public void actionPerformed(ActionEvent event) {
        switch (event.getActionCommand()) {
            case SEND:
                btnSend();
                break;
	    case "LOGIN":
		gui.switchView("LOGIN");
		break;
	    case "SIGNUP":
		gui.switchView("SIGNUP");
		break;
	    case "SUBMIT_LOGIN":
		handlerForLogin();
		break;
	    case "SUBMIT_SIGNUP":
		handlerForSignup();
		break;
            default:
                // TODO: Need to Add more actions
                break;
        }
    }

    // Get the selected user and typed text from the chat window
    public void btnSend() {
        String recipient = chatWindow.getSelectedRecipient();
        String text = chatWindow.getMessageText();
        if (recipient == null || text.isEmpty()) {
            return;
        }
        sendMessage(recipient, text);
    }

    // Connect to the server
    public void connect(String host, int port, String accountUsername) {
        Thread receiveThread = new Thread(() -> {
            String result = "Disconnected from server";
            try (Socket connection = new Socket()) {

                connection.connect(new InetSocketAddress(host, port), 5000);
                socket = connection;

                DataInputStream input = new DataInputStream(connection.getInputStream());
                output = new DataOutputStream(connection.getOutputStream());

                // Nimai: Sends the signed-in username so chat can display it.
                writeFrame("JOIN|" + accountUsername);
                while (!connection.isClosed()) {
                    String received = input.readUTF();
                    if (received.startsWith("JOIN_FAILED|")) {
                        result = received.substring("JOIN_FAILED|".length());
                        break;
                    }
                    handleServerMessage(received);
                }

            } catch (IOException e) {
                result = "Connection to " + host + ":" + port + " failed: " + e.getMessage();
            } finally {
                connected = false;
                output = null;
                socket = null;
                SwingUtilities.invokeLater(chatWindow::failPendingMessages);
                showStatus(result, false);
            }
        }, "chat-receive-thread");

        receiveThread.setDaemon(true);
        receiveThread.start();
    }

    // Deciding whether a received line is our username, a message or a server notice
    private void handleServerMessage(String received) {
        // Nimai: Matches confirmations and read receipts to the original message ID.
        String[] frame = received.split("\\|", 5);
        switch (frame[0]) {
            case "ROOM2", "DIRECT2" -> {
                if (frame.length == 5) {
                    Instant time = Instant.ofEpochMilli(Long.parseLong(frame[3]));
                    SwingUtilities.invokeLater(() -> chatWindow.addIncoming(frame[1],
                            frame[2], frame[4], time, frame[0].equals("ROOM2")));
                }
                return;
            }
            case "SENT2" -> {
                if (frame.length == 3) {
                    Instant time = Instant.ofEpochMilli(Long.parseLong(frame[2]));
                    SwingUtilities.invokeLater(() -> chatWindow.updateMessage(frame[1], time, ""));
                }
                return;
            }
            case "FAILED2", "READ2" -> {
                if (frame.length >= 2) {
                    String status = frame[0].equals("READ2") ? "Read" : "Not sent";
                    SwingUtilities.invokeLater(() -> chatWindow.updateMessage(frame[1], null, status));
                    if (frame[0].equals("FAILED2") && frame.length >= 3) showStatus(frame[2], connected);
                }
                return;
            }
            default -> { }
        }

		if (received.startsWith("CONNECTED|")) {
			username = received.substring("CONNECTED|".length()).trim();
			connected = true;
			SwingUtilities.invokeLater(() -> {
				chatWindow.setMyUsername(username);
				chatWindow.setConnectionStatus("Connected as " + username, true);
			});
			return;
		}

		if (received.startsWith("USERS")) {
			String[] fields = received.split("\\|", -1);
			updateConnectedUsers(java.util.Arrays.asList(fields).subList(1, fields.length));
			return;
		}

		if (received.startsWith("MESSAGE|")) {
			String[] fields = received.split("\\|", 3);
			if (fields.length == 3) {
				SwingUtilities.invokeLater(() ->
						chatWindow.addRoomMessage(fields[1], fields[2], fields[1].equals(username)));
			}
			return;
		}

		if (received.startsWith("DIRECT|")) {
			String[] fields = received.split("\\|", 3);
			if (fields.length == 3) {
				SwingUtilities.invokeLater(() -> chatWindow.addReceivedMessage(fields[1], fields[2]));
			}
			return;
		}

        if (received.startsWith("SENT|")) {
            String[] fields = received.split("\\|", 3);
            if (fields.length == 3) {
                SwingUtilities.invokeLater(() -> chatWindow.addSentMessage(fields[1], fields[2]));
            }
            return;
        }

		if (received.startsWith("NOTICE|")) {
			showStatus(received.substring("NOTICE|".length()), connected);
			return;
		}

        // Server currently sends: Connected as client N. Use message>client 0 or logout.
        if (received.startsWith("Connected as ")) {
            int start = "Connected as ".length();
            int end = received.indexOf('.', start);

            if (end > start) {
                username = received.substring(start, end).trim();
                connected = true;

                SwingUtilities.invokeLater(() -> {
                    chatWindow.setMyUsername(username);
                    chatWindow.setConnectionStatus("Connected as " + username, true);
                });
                return;
            }
        }

        // These are server notices, not messages from other users
        if (received.startsWith("Recipient not connected:")
                || received.startsWith("Use: ")) {
            showStatus(received, connected);
            return;
        }

        // Current server sends private messages as: sender : message
        int separator = received.indexOf(" : ");
        if (separator > 0) {
            String sender = received.substring(0, separator).trim();
            String text = received.substring(separator + 3);

            SwingUtilities.invokeLater(() -> {
                chatWindow.addReceivedMessage(sender, text);
            });
            return;
        }

        // Show unexpected server messages as status
        showStatus(received, connected);
    }

    // Called when the real Send button or Enter is pressed
    // Nimai: Shows a pending bubble immediately and marks it Not sent if sending fails.
    private void sendMessage(String recipient, String text) {
        String id = UUID.randomUUID().toString();
        chatWindow.addPending(id, recipient, text);
        chatWindow.clearMessageIfUnchanged(text);
        if (!connected || text.length() > 4000) {
            chatWindow.updateMessage(id, null, "Not sent");
            if (text.length() > 4000) showStatus("Messages can contain up to 4000 characters", connected);
            return;
        }

        boolean room = ChatWindow.TEAM_CHAT.equals(recipient);
        sendThread.execute(() -> {
            try {
                writeFrame(room ? "CHAT2|" + id + "|" + text
                        : "DM2|" + id + "|" + recipient + "|" + text);
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> chatWindow.updateMessage(id, null, "Not sent"));
                showStatus("Could not send message: " + e.getMessage(), connected);
            }
        });
    }

    private void sendReceipt(String sender, String id) {
        if (!connected) return;
        sendThread.execute(() -> {
            try {
                writeFrame("READ2|" + sender + "|" + id);
            } catch (IOException e) {
                showStatus("Could not send read receipt: " + e.getMessage(), connected);
            }
        });
    }

    private void writeFrame(String frame) throws IOException {
        DataOutputStream stream = output;
        if (stream == null) throw new IOException("Not connected");
        synchronized (stream) {
            stream.writeUTF(frame);
            stream.flush();
        }
    }

    // TODO: Server.active has the connected client handlers, but the server
    // does not send the user list to clients. When we fixed it then
    // call this method with the real usernames instead of sample names.
    public void updateConnectedUsers(List<String> usernames) {
        SwingUtilities.invokeLater(() -> chatWindow.setConnectedUsers(usernames));
    }

    // TODO: Login and Create Account will be added by the TA.

    // TODO: Group chats

    // Show server or connection notices on Swing's UI thread
    private void showStatus(String text, boolean isConnected) {
        SwingUtilities.invokeLater(() -> chatWindow.setConnectionStatus(text, isConnected));
    }

    // Close the socket when the application window closes
    public void disconnect() {
        connected = false;
        Socket connection = socket;
        if (connection != null) {
            try {
                connection.close();
            } catch (IOException ignored) {
                // Socket may already be closed
            }
        }
        sendThread.shutdownNow();
    }
//tylissa: handlers for logins and new users
	private void handlerForLogin() {
		String user = gui.loginUsernameField.getText().trim().toLowerCase(Locale.ROOT);
		String pass = new String(gui.loginPasswordField.getPassword());

		//checks if the user is in the system
		if (LoginCode.login(user, pass)) {
			gui.dispose();
			onLoginSuccess.accept(user);
		} else {
			gui.statusLabel.setForeground(new Color(220, 53, 69));
			gui.statusLabel.setText("Invalid username or password.");
		}
	}
	private void handlerForSignup() {
		String first = gui.fNameField.getText().trim();
		String last = gui.lNameField.getText().trim();
		String pass = new String(gui.signupPasswordField.getPassword());
		
		
		if (first.isEmpty() || last.isEmpty() || pass.isEmpty()) {
			gui.label.setForeground(new Color(220, 53, 69));
			gui.label.setText("Please fill out all fields.");
			return;
		}
		
		//sets the username
		String finalUsername = LoginCode.setUsername(
				first.toLowerCase(Locale.ROOT), last.toLowerCase(Locale.ROOT));
		List<String> passwordReqs = LoginCode.checkPassword(pass);
		
		/* 
		 * determines if the password meets all requirements or not
		 * if not, it tells the user what's wrong
		 */
		if(passwordReqs.isEmpty()) {
			LoginCode.addUser(finalUsername, pass);
			gui.label.setForeground(new Color(25, 135, 84));
			gui.label.setText("Account created! Your username is: " + finalUsername);
			gui.fNameField.setText("");
			gui.lNameField.setText("");
			gui.signupPasswordField.setText(" ");
			gui.passFeedback.setText(" ");
		} else {
			gui.label.setText("Your password is missing: ");
			gui.label.setForeground(Color.RED);
			StringBuilder message = new StringBuilder();
			for(String s: passwordReqs) {
				message.append("[x] ").append(s).append("\n");
			}
			gui.passFeedback.setText(message.toString());
			gui.signupPasswordField.setText("");
		}
	}
}
