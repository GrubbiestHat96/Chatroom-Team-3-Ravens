
/**
 *
 * @author (Nimai K, Shashanth)
 * @version (v1.0 10/15/2026)
 */

package messaging;

import java.util.Properties;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;

import model.Message;

public class MessageQueue implements AutoCloseable {
    private final KafkaProducer<String, String> producer;
    private final String topic = "chat-msg";

    public MessageQueue() {
        this("0.0.0.0:5000");
    }

    public MessageQueue(String bootstrapServers) {
        Properties settings = new Properties();

        settings.put("bootstrap.servers", bootstrapServers);
        settings.put("key.serializer", StringSerializer.class.getName());
        settings.put("value.serializer", StringSerializer.class.getName());
        settings.put("acks", "all");
        settings.put("max.block.ms", "5000");
        settings.put("request.timeout.ms", "5000");
        settings.put("delivery.timeout.ms", "10000");

        producer = new KafkaProducer<>(settings);
    }

    public void sendMessage(Message message) throws Exception {
        publish(topic, message.getSender(), message.getTxt());
        System.out.println("Sent: " + message);
    }

    public void publish(String destination, String key, String value)
            throws java.util.concurrent.ExecutionException, InterruptedException {
        producer.send(new ProducerRecord<>(destination, key, value)).get();
    }

    @Override
    public void close() {
        producer.close();
    }
}
