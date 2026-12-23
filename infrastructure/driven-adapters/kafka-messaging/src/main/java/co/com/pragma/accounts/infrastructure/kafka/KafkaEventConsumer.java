package co.com.pragma.accounts.infrastructure.kafka;

import co.com.pragma.accounts.ports.accounts.IIdempotencyStore;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.BatchAcknowledgingMessageListener;
import org.springframework.kafka.listener.ConsumerAwareRebalanceListener;
import org.springframework.kafka.support.Acknowledgment;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;

/**
 * Consumidor Kafka reactivo sobre Spring for Apache Kafka, con DEAD LETTER TOPIC
 * (MSG-O-002) e IDEMPOTENCIA (MSG-O-001). El contenedor entrega un lote y el hilo
 * del consumidor no espera: procesa la tuberia reactiva y, mientras tanto, el
 * contenedor deja las particiones en pausa y sigue haciendo poll. Reglas:
 *  - Los registros de una particion se procesan en orden y de uno en uno; las
 *    particiones de un lote, en paralelo. Los lotes se procesan de uno en uno.
 *  - Ack (commit) del lote SOLO cuando cada registro se proceso o quedo en el DLT
 *    (MSG-O-003).
 *  - Un registro que falla se reintenta y luego va a <topic>.DLT. Kafka no tiene
 *    DLQ en el broker: el topico debe crearse en la infraestructura.
 *  - Si la publicacion en el DLT falla se reintenta con backoff, sin ack: ante un
 *    reinicio el lote se vuelve a entregar.
 *  - La tuberia nunca termina en error: un fallo jamas confirma offsets.
 *  - La clave (topic:partition:offset) se registra SOLO despues de procesar con
 *    exito. Un fallo entre ambos pasos repite el efecto: debe ser idempotente.
 */
public class KafkaEventConsumer
    implements BatchAcknowledgingMessageListener<String, String>, ConsumerAwareRebalanceListener {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventConsumer.class);
    private static final Duration DEDUPE_TTL = Duration.ofHours(6);
    private static final String DEAD_LETTER_SUFFIX = ".DLT";
    private static final Duration RETRY_DELAY = Duration.ofSeconds(1);
    private static final long MAX_RETRIES = 3;
    private static final Duration PROCESSING_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration MAX_BACKOFF = Duration.ofSeconds(30);
    /** Espera maxima del lote en curso al detenerse o perder particiones. */
    private static final Duration DRAIN_TIMEOUT = Duration.ofSeconds(20);

    private final Function<ConsumerRecord<String, String>, Mono<Void>> processor;
    private final IIdempotencyStore idempotencyStore;
    private final KafkaOperations<String, String> deadLetters;

    private final Duration drainTimeout;
    private final Object idle = new Object();
    private int pendingBatches;
    private Sinks.Many<Batch> batches;
    private Disposable subscription;
    private volatile boolean running;

    public KafkaEventConsumer(Function<ConsumerRecord<String, String>, Mono<Void>> processor,
                              IIdempotencyStore idempotencyStore,
                              KafkaOperations<String, String> deadLetters) {
        this(processor, idempotencyStore, deadLetters, DRAIN_TIMEOUT);
    }

    KafkaEventConsumer(Function<ConsumerRecord<String, String>, Mono<Void>> processor,
                       IIdempotencyStore idempotencyStore,
                       KafkaOperations<String, String> deadLetters,
                       Duration drainTimeout) {
        this.drainTimeout = drainTimeout;
        this.processor = processor;
        this.idempotencyStore = idempotencyStore;
        this.deadLetters = deadLetters;
    }

    /** Se llama antes de arrancar el contenedor. */
    public synchronized void start() {
        synchronized (idle) {
            pendingBatches = 0;
        }
        batches = Sinks.many().unicast().onBackpressureBuffer();
        subscription = batches.asFlux().concatMap(this::process).subscribe();
        running = true;
    }

    /**
     * Deja de aceptar lotes y espera (acotado) al que esta en curso. Se llama antes
     * de detener el contenedor, que al parar confirma los acks pendientes.
     */
    public void drain() {
        running = false;
        awaitIdle();
    }

    /** Cancela lo que quede. Sin ack, esos registros se vuelven a entregar. */
    public synchronized void stop() {
        running = false;
        if (subscription != null) {
            subscription.dispose();
        }
    }

    /** Lotes entregados y aun sin confirmar: con la pausa del contenedor es como mucho uno. */
    int pendingBatches() {
        synchronized (idle) {
            return pendingBatches;
        }
    }

    @Override
    public void onMessage(List<ConsumerRecord<String, String>> records, Acknowledgment acknowledgment) {
        if (!running) {
            return; // deteniendose: sin ack, el lote se vuelve a entregar
        }
        synchronized (idle) {
            pendingBatches++;
        }
        batches.emitNext(new Batch(records, acknowledgment), Sinks.EmitFailureHandler.FAIL_FAST);
    }

    /** Antes de ceder particiones: termina el lote en curso para que su ack se confirme. */
    @Override
    public void onPartitionsRevokedBeforeCommit(Consumer<?, ?> consumer,
                                                Collection<TopicPartition> partitions) {
        if (running) {
            awaitIdle();
        }
    }

    private Mono<Void> process(Batch batch) {
        return processPartitions(batch.records())
            .retryWhen(Retry.backoff(Long.MAX_VALUE, RETRY_DELAY)
                .maxBackoff(MAX_BACKOFF)
                .doBeforeRetry(signal -> log.warn("Fallo el lote Kafka, se repite", signal.failure())))
            .then(Mono.<Void>fromRunnable(batch.acknowledgment()::acknowledge))
            .onErrorResume(error -> {
                log.error("No se pudo confirmar el lote Kafka; se volvera a entregar", error);
                return Mono.empty();
            })
            .doFinally(signal -> batchDone());
    }

    Mono<Void> processPartitions(List<ConsumerRecord<String, String>> records) {
        Map<TopicPartition, List<ConsumerRecord<String, String>>> byPartition = records.stream()
            .collect(Collectors.groupingBy(
                record -> new TopicPartition(record.topic(), record.partition()),
                LinkedHashMap::new, Collectors.toList()));
        return Flux.fromIterable(byPartition.values())
            .flatMap(partition -> Flux.fromIterable(partition)
                .concatMap(this::handleRecord)
                .subscribeOn(Schedulers.boundedElastic()))
            .then();
    }

    Mono<Void> handleRecord(ConsumerRecord<String, String> record) {
        String key = "kafka:" + record.topic() + ":" + record.partition() + ":" + record.offset();
        return Mono.defer(() -> idempotencyStore.isMarked(key))
            .flatMap(alreadyProcessed -> {
                if (Boolean.TRUE.equals(alreadyProcessed)) {
                    log.info("Registro Kafka duplicado offset={}; se ignora", record.offset());
                    return Mono.<Void>empty();
                }
                return Mono.defer(() -> processor.apply(record))
                    .timeout(PROCESSING_TIMEOUT)
                    .then(markProcessed(key, record));
            })
            .retryWhen(Retry.fixedDelay(MAX_RETRIES, RETRY_DELAY)
                .onRetryExhaustedThrow((spec, signal) -> signal.failure()))
            .onErrorResume(error -> publishToDeadLetter(record, error));
    }

    /** El efecto ya se aplico: si el registro falla, se da por procesado igual. */
    private Mono<Void> markProcessed(String key, ConsumerRecord<String, String> record) {
        return Mono.defer(() -> idempotencyStore.markIfFirst(key, DEDUPE_TTL))
            .then()
            .onErrorResume(error -> {
                log.warn("Registro Kafka offset={} procesado pero no registrado para deduplicacion",
                    record.offset(), error);
                return Mono.empty();
            });
    }

    /** Conserva clave, valor y headers. No incluye el mensaje de la excepcion (puede traer datos). */
    private Mono<Void> publishToDeadLetter(ConsumerRecord<String, String> record, Throwable failure) {
        // send() puede bloquear esperando metadata: fuera de los hilos no bloqueantes.
        return Mono.defer(() -> Mono.fromFuture(deadLetters.send(deadLetter(record, failure))))
            .subscribeOn(Schedulers.boundedElastic())
            .then()
            // el siguiente registro no debe procesarse en el hilo de red del productor.
            .publishOn(Schedulers.boundedElastic())
            .doOnSuccess(done -> log.error("Registro Kafka offset={} enviado al DLT",
                record.offset(), failure))
            .retryWhen(Retry.backoff(Long.MAX_VALUE, RETRY_DELAY)
                .maxBackoff(MAX_BACKOFF)
                .doBeforeRetry(signal -> log.warn("No se pudo publicar en el DLT offset={}",
                    record.offset(), signal.failure())));
    }

    private ProducerRecord<String, String> deadLetter(ConsumerRecord<String, String> record,
                                                      Throwable failure) {
        ProducerRecord<String, String> deadLetter =
            new ProducerRecord<>(record.topic() + DEAD_LETTER_SUFFIX, record.key(), record.value());
        record.headers().forEach(header -> deadLetter.headers().add(header));
        deadLetter.headers()
            .add("x-original-topic", record.topic().getBytes(StandardCharsets.UTF_8))
            .add("x-original-partition", String.valueOf(record.partition()).getBytes(StandardCharsets.UTF_8))
            .add("x-original-offset", String.valueOf(record.offset()).getBytes(StandardCharsets.UTF_8))
            .add("x-failure-class", failure.getClass().getName().getBytes(StandardCharsets.UTF_8));
        return deadLetter;
    }

    private void batchDone() {
        synchronized (idle) {
            pendingBatches--;
            idle.notifyAll();
        }
    }

    private void awaitIdle() {
        long deadline = System.nanoTime() + drainTimeout.toNanos();
        synchronized (idle) {
            long remaining = drainTimeout.toNanos();
            while (pendingBatches > 0 && remaining > 0) {
                try {
                    idle.wait(Math.max(1, Duration.ofNanos(remaining).toMillis()));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
                remaining = deadline - System.nanoTime();
            }
        }
    }

    private record Batch(List<ConsumerRecord<String, String>> records, Acknowledgment acknowledgment) {
    }
}
