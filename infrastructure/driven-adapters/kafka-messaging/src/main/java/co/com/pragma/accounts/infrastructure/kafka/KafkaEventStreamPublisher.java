package co.com.pragma.accounts.infrastructure.kafka;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import co.com.pragma.accounts.model.exception.ErrorCatalog;
import co.com.pragma.accounts.model.exception.TechnicalException;
import co.com.pragma.accounts.ports.accounts.IEventStreamPublisher;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaOperations;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Productor de eventos a Kafka con Spring for Apache Kafka. Usa accountId como clave de
 * particion (preserva orden por agregado). Serializa con esquema versionado y
 * traduce el fallo tecnico. El header schemaVersion documenta el contrato (MSG-O-004).
 */
@RequiredArgsConstructor
public class KafkaEventStreamPublisher implements IEventStreamPublisher {

    private static final String SCHEMA_VERSION = "1";

    private final KafkaOperations<String, String> kafkaTemplate;
    private final String topic;

    @Override
    public Mono<Void> publish(AccountEvent event) {
        // send() puede bloquear esperando metadata, y su future termina en el hilo de red
        // del productor: ni una cosa ni la otra debe ocurrir en el event loop.
        return Mono.defer(() -> Mono.fromFuture(kafkaTemplate.send(toRecord(event))))
            .subscribeOn(Schedulers.boundedElastic())
            .then()
            .publishOn(Schedulers.parallel())
            .onErrorMap(e -> new TechnicalException(
                ErrorCatalog.UNEXPECTED_ERROR.code(), "Kafka publish failed", e));
    }

    private ProducerRecord<String, String> toRecord(AccountEvent event) {
        ProducerRecord<String, String> record =
            new ProducerRecord<>(topic, event.accountId(), serialize(event));
        record.headers().add("schemaVersion", SCHEMA_VERSION.getBytes());
        record.headers().add("eventType", event.type().getBytes());
        return record;
    }

    private String serialize(AccountEvent event) {
        return "{\"schemaVersion\":\"" + SCHEMA_VERSION + "\","
            + "\"accountId\":\"" + event.accountId() + "\","
            + "\"eventId\":\"" + event.eventId() + "\","
            + "\"type\":\"" + event.type() + "\","
            + "\"occurredAt\":\"" + event.occurredAt() + "\"}";
    }
}
