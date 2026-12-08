package server;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import database.DatabaseManager;
import model.Message;

public class Server {
    private final DatabaseManager database = new DatabaseManager();
    private final ConcurrentSkipListMap<String, ClientHandler> clients = new ConcurrentSkipListMap<>();

    private record ReceiptKey(String sender, String id) {}
    private record PendingReceipt(String recipient) {}
    private final ConcurrentHashMap<ReceiptKey, PendingReceipt> receipts = new ConcurrentHashMap<>();

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5001;
        String broker = args.length > 1 ? args[1] : "localhost:9092";
        new Server().serve(port, broker);
    }

    private void serve(int port, String broker) throws Exception {
        try (ServerSocket listener = new ServerSocket(port);
             KafkaChat chat = new KafkaChat(broker, this::deliver);
             var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            System.out.println("Ravens Chat listening on port " + listener.getLocalPort()
                    + " with Kafka at " + broker);
            while (true) {
                Socket socket = listener.accept();
                workers.submit(() -> handle(socket, chat));
            }
        }
    }

    private void handle(Socket socket, KafkaChat chat) {
        String joinedUsername = null;
        try (socket;
             var input = new DataInputStream(socket.getInputStream());
             var output = new DataOutputStream(socket.getOutputStream())) {
            var client = new ClientHandler(socket, output);
            // Nimai: Registers the signed-in username in the chat user list.
            socket.setSoTimeout(5000);
            String join = input.readUTF();
            socket.setSoTimeout(0);
            String username = join.startsWith("JOIN|") ? join.substring(5) : "";
            if (username.isBlank() || username.length() > 64 || username.indexOf('|') >= 0
                    || username.codePoints().anyMatch(Character::isISOControl)
                    || username.equalsIgnoreCase("Team Chat")) {
                client.send("JOIN_FAILED|A valid account username is required.");
                return;
            }

            synchronized (clients) {
                if (clients.containsKey(username)) {
                    client.send("JOIN_FAILED|This username is already connected: " + username);
                    return;
                }
                client.send("CONNECTED|" + username);
                clients.put(username, client);
                joinedUsername = username;
                sendUserList();
            }
            while (true) {
                String request = input.readUTF();
                if (request.equalsIgnoreCase("logout")) return;
                if (request.startsWith("READ2|")) {
                    forwardReceipt(username, request);
                } else if (request.startsWith("CHAT2|") || request.startsWith("DM2|")) {
                    publishTracked(username, client, request, chat);
                } else {
                    handleMessage(username, client, request, chat);
                }
            }
        } catch (IOException ignored) {
            // A client can close its window at any time.
        } finally {
            if (joinedUsername != null) {
                String username = joinedUsername;
                synchronized (clients) {
                    clients.remove(username);
                    receipts.entrySet().removeIf(entry -> entry.getKey().sender().equals(username)
                            || entry.getValue().recipient().equals(username));
                    sendUserList();
                }
            }
        }
    }

    private void handleMessage(String sender, ClientHandler client, String request, KafkaChat chat)
            throws IOException {
        String recipient = "";
        String message;
        if (request.startsWith("CHAT|")) {
            message = request.substring(5).strip();
        } else if (request.startsWith("DM|") && request.split("\\|", 3).length == 3) {
            String[] fields = request.split("\\|", 3);
            recipient = fields[1];
            message = fields[2].strip();
        } else {
            int separator = request.lastIndexOf('>');
            if (separator < 0) {
                client.send("NOTICE|Use Team Chat or message>username");
                return;
            }
            recipient = request.substring(separator + 1).strip();
            message = request.substring(0, separator).strip();
        }
        if (message.isEmpty() || message.length() > 4000) {
            client.send("NOTICE|Enter a message between 1 and 4000 characters.");
            return;
        }
        if (!request.startsWith("CHAT|") && !clients.containsKey(recipient)) {
            client.send("NOTICE|Recipient not connected: " + recipient);
            return;
        }
        try {
            chat.publish(recipient + "|" + sender + "|" + message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Chat worker interrupted", e);
        } catch (java.util.concurrent.ExecutionException | org.apache.kafka.common.KafkaException e) {
            client.send("NOTICE|Kafka could not confirm the message. Check the broker and try again.");
        }
    }

    // Nimai: Carries the message ID and send time through Kafka for per-message feedback.
    private void publishTracked(String sender, ClientHandler client, String request, KafkaChat chat)
            throws IOException {
        boolean room = request.startsWith("CHAT2|");
        String[] fields = request.split("\\|", room ? 3 : 4);
        if (fields.length != (room ? 3 : 4)) return;
        String id = fields[1];
        try {
            if (!UUID.fromString(id).toString().equals(id)) return;
        } catch (IllegalArgumentException e) {
            return;
        }

        String recipient = room ? "" : fields[2];
        String text = fields[fields.length - 1].strip();
        if (text.isEmpty() || text.length() > 4000) {
            client.send("FAILED2|" + id + "|Enter a message between 1 and 4000 characters.");
            return;
        }
        if (!room && !clients.containsKey(recipient)) {
            client.send("FAILED2|" + id + "|Recipient not connected: " + recipient);
            return;
        }

        try {
            chat.publish("V2|" + id + "|" + System.currentTimeMillis() + "|"
                    + recipient + "|" + sender + "|" + text);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Chat worker interrupted", e);
        } catch (java.util.concurrent.ExecutionException | org.apache.kafka.common.KafkaException e) {
            client.send("FAILED2|" + id + "|Kafka could not confirm the message.");
        }
    }

    private void deliverTracked(String event) {
        String[] fields = event.split("\\|", 6);
        if (fields.length != 6) return;
        String id = fields[1];
        String time = fields[2];
        String recipient = fields[3];
        String sender = fields[4];
        String payload = id + "|" + sender + "|" + time + "|" + fields[5];
        String confirmation = "SENT2|" + id + "|" + time;
        if (recipient.isEmpty()) {
            clients.forEach((name, client) -> {
                if (!name.equals(sender)) client.trySend("ROOM2|" + payload);
            });
            sendTo(sender, confirmation);
            return;
        }

        ReceiptKey key = new ReceiptKey(sender, id);
        PendingReceipt pending = new PendingReceipt(recipient);
        synchronized (pending) {
            // Register before sending so a fast recipient can acknowledge safely.
            if (clients.containsKey(sender)) receipts.put(key, pending);
            if (sendTo(recipient, "DIRECT2|" + payload)) {
                database.storeMessage(recipient, new Message(sender, fields[5]));
                sendTo(sender, confirmation);
            } else {
                receipts.remove(key, pending);
                sendTo(sender, "FAILED2|" + id + "|Recipient disconnected: " + recipient);
            }
        }
    }

    // Nimai: Forwards a read receipt only when it comes from the intended recipient.
    private void forwardReceipt(String reader, String request) {
        String[] fields = request.split("\\|", 3);
        if (fields.length != 3) return;
        ReceiptKey key = new ReceiptKey(fields[1], fields[2]);
        PendingReceipt pending = receipts.get(key);
        if (pending == null || !pending.recipient().equals(reader)) return;
        synchronized (pending) {
            if (receipts.remove(key, pending)) sendTo(key.sender(), "READ2|" + key.id());
        }
    }

    private void deliver(String event) {
        if (event.startsWith("V2|")) {
            deliverTracked(event);
            return;
        }
        String[] fields = event.split("\\|", 3);
        if (fields.length != 3) return;
        String recipient = fields[0];
        String sender = fields[1];
        String message = fields[2];
        if (recipient.isEmpty()) {
            broadcast("MESSAGE|" + sender + "|" + message);
            return;
        }
        if (sendTo(recipient, "DIRECT|" + sender + "|" + message)) {
            database.storeMessage(recipient, new Message(sender, message));
            sendTo(sender, "SENT|" + recipient + "|" + message);
        } else {
            sendTo(sender, "NOTICE|Recipient disconnected: " + recipient);
        }
    }

    private boolean sendTo(String username, String frame) {
        ClientHandler client = clients.get(username);
        return client != null && client.trySend(frame);
    }

    private void sendUserList() {
        String list = clients.keySet().stream().collect(Collectors.joining("|"));
        broadcast("USERS|" + list);
    }

    private void broadcast(String frame) {
        for (ClientHandler client : List.copyOf(clients.values())) client.trySend(frame);
    }

    private record ClientHandler(Socket socket, DataOutputStream output) {
        void send(String frame) throws IOException {
            synchronized (output) {
                output.writeUTF(frame);
                output.flush();
            }
        }

        boolean trySend(String frame) {
            try {
                send(frame);
                return true;
            } catch (IOException e) {
                try { socket.close(); } catch (IOException ignored) {}
                return false;
            }
        }
    }
}
