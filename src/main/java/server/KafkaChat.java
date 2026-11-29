package server;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import messaging.MessageQueue;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.serialization.StringDeserializer;

final class KafkaChat implements AutoCloseable {
    private static final String TOPIC = "ravens-chat";
    private final String session = UUID.randomUUID().toString();
    private final MessageQueue producer;
    private final KafkaConsumer<String, String> consumer;
    private final Thread reader;

    KafkaChat(String broker, Consumer<String> deliver) throws Exception {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", broker,
                "default.api.timeout.ms", "8000", "request.timeout.ms", "5000"))) {
            try {
                admin.createTopics(List.of(new NewTopic(TOPIC, 1, (short) 1)))
                        .all().get(10, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                if (!(e.getCause() instanceof TopicExistsException)) {
                    throw new IllegalStateException("Kafka at " + broker + " is unavailable", e);
                }
            }
        }

        consumer = new KafkaConsumer<>(Map.of("bootstrap.servers", broker,
                "enable.auto.commit", "false", "default.api.timeout.ms", "8000"),
                new StringDeserializer(), new StringDeserializer());
        try {
            TopicPartition partition = new TopicPartition(TOPIC, 0);
            consumer.assign(List.of(partition));
            consumer.seekToEnd(List.of(partition));
            consumer.position(partition);
            producer = new MessageQueue(broker);
        } catch (RuntimeException e) {
            consumer.close(Duration.ofSeconds(2));
            throw e;
        }

        reader = Thread.ofPlatform().daemon().name("ravens-kafka-consumer").start(() -> {
            try (consumer) {
                while (true) {
                    for (var record : consumer.poll(Duration.ofMillis(300))) {
                        if (session.equals(record.key())) deliver.accept(record.value());
                    }
                }
            } catch (WakeupException ignored) {
                // Normal server shutdown.
            }
        });
    }

    void publish(String event) throws ExecutionException, InterruptedException {
        producer.publish(TOPIC, session, event);
    }

    @Override
    public void close() {
        consumer.wakeup();
        producer.close();
    }
}
