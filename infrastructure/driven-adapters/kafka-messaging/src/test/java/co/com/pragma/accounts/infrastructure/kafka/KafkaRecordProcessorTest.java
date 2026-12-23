package co.com.pragma.accounts.infrastructure.kafka;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

class KafkaRecordProcessorTest {

    @Test
    void shouldProcessRecordWithoutError() {
        KafkaRecordProcessor processor = new KafkaRecordProcessor();
        ConsumerRecord<String, String> record =
            new ConsumerRecord<>("accounts.events", 0, 0L, "acc-1", "{\"event\":\"created\"}");

        StepVerifier.create(processor.apply(record)).verifyComplete();
    }
}
