
package server;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Constructor;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentSkipListMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import database.DatabaseManager;
import model.Message;

class ServerStorageIntegrationTest {

    @Test
    void deliveredMessagesAreStored() throws Exception {
        Server server = new Server();

        try (ServerSocket listener = new ServerSocket(0);
             Socket receiver = new Socket(
                     "127.0.0.1", listener.getLocalPort());
             Socket connection = listener.accept()) {

            receiver.setSoTimeout(3000);

            // Create a connected test client.
            Class<?> handlerClass =
                    Class.forName("server.Server$ClientHandler");

            Constructor<?> constructor =
                    handlerClass.getDeclaredConstructor(
                            Socket.class, DataOutputStream.class);

            constructor.setAccessible(true);

            Object handler = constructor.newInstance(
                    connection,
                    new DataOutputStream(connection.getOutputStream()));

            var clientsField =
                    Server.class.getDeclaredField("clients");
            clientsField.setAccessible(true);

            @SuppressWarnings("unchecked")
            var clients =
                    (ConcurrentSkipListMap<String, Object>)
                    clientsField.get(server);

            clients.put("Bob", handler);

            var deliver =
                    Server.class.getDeclaredMethod(
                            "deliver", String.class);
            deliver.setAccessible(true);

            DataInputStream input =
                    new DataInputStream(receiver.getInputStream());

            // Test the older direct-message format.
            deliver.invoke(server, "Bob|Alice|Hello Bob");

            assertEquals(
                    "DIRECT|Alice|Hello Bob",
                    input.readUTF());

            // Test the newer tracked-message format.
            String id = UUID.randomUUID().toString();

            deliver.invoke(server,
                    "V2|" + id + "|12345|Bob|Alice|Second message");

            assertEquals(
                    "DIRECT2|" + id + "|Alice|12345|Second message",
                    input.readUTF());

            // Check whether the server stored both messages.
            var databaseField =
                    Server.class.getDeclaredField("database");
            databaseField.setAccessible(true);

            DatabaseManager database =
                    (DatabaseManager) databaseField.get(server);

            List<Message> history =
                    database.fetchMessagesByReceiverId("Bob");

            assertEquals(2, history.size());
            assertEquals("Alice", history.get(0).getSender());
            assertEquals("Hello Bob", history.get(0).getTxt());
            assertEquals("Second message", history.get(1).getTxt());

            // Other receivers should have no messages.
            assertTrue(
                    database.fetchMessagesByReceiverId("Charlie").isEmpty());
        }
    }
}
