package co.com.pragma.accounts.infrastructure.kafka;

import co.com.pragma.accounts.ports.accounts.IIdempotencyStore;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.kafka.receiver.KafkaReceiver;
import reactor.kafka.receiver.ReceiverRecord;
import reactor.kafka.sender.KafkaSender;
import reactor.kafka.sender.SenderRecord;
import reactor.util.retry.Retry;

/**
 * Consumidor Kafka reactivo con DEAD LETTER TOPIC (MSG-O-002) e IDEMPOTENCIA
 * (MSG-O-001). Reglas:
 *  - Los registros de una particion se procesan en orden y de uno en uno: el ack
 *    de uno posterior nunca salta a uno anterior sin resolver.
 *  - Ack (commit) SOLO tras procesar con exito o tras publicar en el DLT (MSG-O-003).
 *  - Un registro que falla se reintenta y luego va a <topic>.DLT. Kafka no tiene
 *    DLQ en el broker: el topico debe crearse en la infraestructura.
 *  - Si la publicacion en el DLT falla no hay ack: el stream se resuscribe con
 *    retry+backoff+jitter y el registro se vuelve a entregar.
 *  - La clave (topic:partition:offset) se registra SOLO despues de procesar con
 *    exito. Un fallo entre ambos pasos repite el efecto: debe ser idempotente.
 */
@RequiredArgsConstructor
public class KafkaEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventConsumer.class);
    private static final Duration DEDUPE_TTL = Duration.ofHours(6);
    private static final String DEAD_LETTER_SUFFIX = ".DLT";
    private static final Duration RETRY_DELAY = Duration.ofSeconds(1);
    private static final long MAX_RETRIES = 3;

    private final KafkaReceiver<String, String> kafkaReceiver;
    private final Function<ReceiverRecord<String, String>, Mono<Void>> processor;
    private final IIdempotencyStore idempotencyStore;
    private final KafkaSender<String, String> deadLetterSender;

    private Disposable subscription;

    public void start() {
        subscription = consume().subscribe();
    }

    public void stop() {
        if (subscription != null) {
            subscription.dispose();
        }
    }

    Flux<Void> consume() {
        return Flux.defer(kafkaReceiver::receive)
            .groupBy(record -> record.receiverOffset().topicPartition())
            // sin limite de grupos: hay uno por particion asignada y ninguno completa.
            .flatMap(partition -> partition.concatMap(this::handleRecord), Integer.MAX_VALUE)
            .retryWhen(Retry.backoff(Long.MAX_VALUE, Duration.ofSeconds(1))
                .maxBackoff(Duration.ofSeconds(30))
                .jitter(0.5)
                .doBeforeRetry(sig -> log.warn("Kafka consume error, resuscribiendo", sig.failure())));
    }

    Mono<Void> handleRecord(ReceiverRecord<String, String> record) {
        String key = "kafka:" + record.topic() + ":" + record.partition() + ":" + record.offset();
        return idempotencyStore.isMarked(key)
            .flatMap(alreadyProcessed -> {
                if (Boolean.TRUE.equals(alreadyProcessed)) {
                    log.info("Registro Kafka duplicado offset={}; se ignora", record.offset());
                    return Mono.<Void>empty();
                }
                return Mono.defer(() -> processor.apply(record))
                    .then(markProcessed(key, record));
            })
            .retryWhen(Retry.fixedDelay(MAX_RETRIES, RETRY_DELAY)
                .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
            // si el DLT tambien falla, el error sigue y no se hace ack.
            .onErrorResume(error -> publishToDeadLetter(record, error))
            .then(Mono.fromRunnable(() -> record.receiverOffset().acknowledge()));
    }

    /** El efecto ya se aplico: si el registro falla, se hace ack igual. */
    private Mono<Void> markProcessed(String key, ReceiverRecord<String, String> record) {
        return Mono.defer(() -> idempotencyStore.markIfFirst(key, DEDUPE_TTL))
            .then()
            .onErrorResume(error -> {
                log.warn("Registro Kafka offset={} procesado pero no registrado para deduplicacion",
                    record.offset(), error);
                return Mono.empty();
            });
    }

    /** Conserva clave, valor y headers. No incluye el mensaje de la excepcion (puede traer datos). */
    private Mono<Void> publishToDeadLetter(ReceiverRecord<String, String> record, Throwable failure) {
        ProducerRecord<String, String> deadLetter =
            new ProducerRecord<>(record.topic() + DEAD_LETTER_SUFFIX, record.key(), record.value());
        record.headers().forEach(header -> deadLetter.headers().add(header));
        deadLetter.headers()
            .add("x-original-topic", record.topic().getBytes(StandardCharsets.UTF_8))
            .add("x-original-partition", String.valueOf(record.partition()).getBytes(StandardCharsets.UTF_8))
            .add("x-original-offset", String.valueOf(record.offset()).getBytes(StandardCharsets.UTF_8))
            .add("x-failure-class", failure.getClass().getName().getBytes(StandardCharsets.UTF_8));

        return deadLetterSender.send(Mono.just(SenderRecord.create(deadLetter, record.offset())))
            .concatMap(result -> result.exception() == null
                ? Mono.<Void>empty()
                : Mono.<Void>error(result.exception()))
            .then()
            .doOnSuccess(done -> log.error("Registro Kafka offset={} enviado al DLT",
                record.offset(), failure));
    }
}
