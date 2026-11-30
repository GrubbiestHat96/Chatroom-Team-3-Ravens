package server;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

public class Server {
    private final ConcurrentSkipListMap<String, ClientHandler> clients = new ConcurrentSkipListMap<>();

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
            for (int nextId = 0; ; nextId++) {
                Socket socket = listener.accept();
                String username = "client " + nextId;
                workers.submit(() -> handle(socket, username, chat));
            }
        }
    }

    private void handle(Socket socket, String username, KafkaChat chat) {
        try (socket;
             var input = new DataInputStream(socket.getInputStream());
             var output = new DataOutputStream(socket.getOutputStream())) {
            var client = new ClientHandler(socket, output);
            client.send("CONNECTED|" + username);
            synchronized (clients) {
                clients.put(username, client);
                sendUserList();
            }
            while (true) {
                String request = input.readUTF();
                if (request.equalsIgnoreCase("logout")) return;
                handleMessage(username, client, request, chat);
            }
        } catch (IOException ignored) {
            // A client can close its window at any time.
        } finally {
            synchronized (clients) {
                if (clients.remove(username) != null) sendUserList();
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
                client.send("NOTICE|Use Team Chat or message>client 0");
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

    private void deliver(String event) {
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
