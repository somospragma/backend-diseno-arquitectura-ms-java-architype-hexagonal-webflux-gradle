package co.com.pragma.accounts.infrastructure.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.ports.accounts.IIdempotencyStore;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.SendResult;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class KafkaEventConsumerTest {

    @SuppressWarnings("unchecked")
    private final KafkaOperations<String, String> deadLetters = mock(KafkaOperations.class);

    @SuppressWarnings("unchecked")
    private void deadLettersConfirm() {
        when(deadLetters.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
    }

    private static IIdempotencyStore inMemoryStore() {
        Set<String> seen = ConcurrentHashMap.newKeySet();
        return new IIdempotencyStore() {
            @Override
            public Mono<Boolean> markIfFirst(String key, Duration ttl) {
                return Mono.just(seen.add(key));
            }

            @Override
            public Mono<Boolean> isMarked(String key) {
                return Mono.just(seen.contains(key));
            }
        };
    }

    private static ConsumerRecord<String, String> record(long offset) {
        ConsumerRecord<String, String> record =
            new ConsumerRecord<>("accounts.events", 0, offset, "acc-1", "{}");
        record.headers().add("eventType", "ACCOUNT_CREATED".getBytes(StandardCharsets.UTF_8));
        return record;
    }

    private KafkaEventConsumer consumer(Function<ConsumerRecord<String, String>, Mono<Void>> processor) {
        return new KafkaEventConsumer(processor, inMemoryStore(), deadLetters, Duration.ofMillis(200));
    }

    @Test
    void shouldAckTheBatchAfterSuccessfulProcessing() {
        Acknowledgment acknowledgment = mock(Acknowledgment.class);
        KafkaEventConsumer consumer = consumer(rec -> Mono.empty());
        consumer.start();

        consumer.onMessage(List.of(record(1L), record(2L)), acknowledgment);

        verify(acknowledgment, org.mockito.Mockito.timeout(2000)).acknowledge(); // MSG-O-003
        consumer.drain();
        consumer.stop();
    }

    @Test
    void shouldIgnoreBatchesOnceStopping() {
        Acknowledgment acknowledgment = mock(Acknowledgment.class);
        KafkaEventConsumer consumer = consumer(rec -> Mono.empty());
        consumer.start();
        consumer.drain();

        consumer.onMessage(List.of(record(1L)), acknowledgment);
        consumer.stop();

        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    void shouldNotAckABatchStillBeingProcessedWhenDrainTimesOut() {
        Acknowledgment acknowledgment = mock(Acknowledgment.class);
        KafkaEventConsumer consumer = consumer(rec -> Mono.never());
        consumer.start();
        consumer.onMessage(List.of(record(1L)), acknowledgment);

        consumer.onPartitionsRevokedBeforeCommit(null, List.of());
        consumer.drain();
        consumer.stop();

        verify(acknowledgment, never()).acknowledge();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldDeadLetterARecordThatKeepsFailing() {
        deadLettersConfirm();
        AtomicInteger attempts = new AtomicInteger();
        KafkaEventConsumer consumer = consumer(rec -> Mono.fromRunnable(() -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("boom");
        }));

        StepVerifier.withVirtualTime(() -> consumer.handleRecord(record(2L)))
            .thenAwait(Duration.ofSeconds(5))
            .verifyComplete();

        assertEquals(4, attempts.get(), "un intento y tres reintentos");
        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(deadLetters).send(sent.capture());
        assertEquals("accounts.events.DLT", sent.getValue().topic());
        assertEquals("acc-1", sent.getValue().key());
        assertEquals("2", new String(sent.getValue().headers().lastHeader("x-original-offset").value()));
        assertEquals("java.lang.IllegalStateException",
            new String(sent.getValue().headers().lastHeader("x-failure-class").value()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldKeepRetryingTheDeadLetterTopicWithoutCompleting() {
        when(deadLetters.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("dlt caido")));
        KafkaEventConsumer consumer = consumer(rec -> Mono.error(new IllegalStateException("boom")));

        StepVerifier.withVirtualTime(() -> consumer.handleRecord(record(2L)))
            .thenAwait(Duration.ofMinutes(5))
            .thenCancel()
            .verify();

        verify(deadLetters, org.mockito.Mockito.atLeast(5)).send(any(ProducerRecord.class));
    }

    @Test
    void shouldDeadLetterARecordWhoseProcessingHangs() {
        deadLettersConfirm();
        KafkaEventConsumer consumer = consumer(rec -> Mono.never());

        StepVerifier.withVirtualTime(() -> consumer.handleRecord(record(4L)))
            .thenAwait(Duration.ofMinutes(3))
            .verifyComplete();
    }

    @Test
    void shouldSkipADuplicate() {
        AtomicInteger processed = new AtomicInteger();
        KafkaEventConsumer consumer = consumer(rec -> Mono.fromRunnable(processed::incrementAndGet));

        StepVerifier.create(consumer.handleRecord(record(3L))).verifyComplete();
        StepVerifier.create(consumer.handleRecord(record(3L))).verifyComplete();

        assertEquals(1, processed.get());
    }

    @Test
    void failedRecordMustBeProcessedAgainOnRedelivery() {
        deadLettersConfirm();
        AtomicInteger attempts = new AtomicInteger();
        KafkaEventConsumer consumer = consumer(rec -> Mono.fromRunnable(() -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("boom");
        }));

        StepVerifier.withVirtualTime(() -> consumer.handleRecord(record(2L)))
            .thenAwait(Duration.ofSeconds(5)).verifyComplete();
        StepVerifier.withVirtualTime(() -> consumer.handleRecord(record(2L)))
            .thenAwait(Duration.ofSeconds(5)).verifyComplete();

        assertEquals(8, attempts.get(), "la reentrega se vuelve a procesar");
        verify(deadLetters, times(2)).send(org.mockito.ArgumentMatchers.<ProducerRecord<String, String>>any());
    }
}
