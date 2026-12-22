package co.com.pragma.accounts.infrastructure.kafka;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.ports.accounts.IIdempotencyStore;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.kafka.receiver.KafkaReceiver;
import reactor.kafka.receiver.ReceiverOffset;
import reactor.kafka.receiver.ReceiverRecord;
import reactor.kafka.sender.KafkaSender;
import reactor.kafka.sender.SenderResult;
import reactor.test.StepVerifier;

class KafkaEventConsumerTest {

    @SuppressWarnings("unchecked")
    private final KafkaReceiver<String, String> receiver = mock(KafkaReceiver.class);

    /** DLT que confirma cada envio. */
    @SuppressWarnings("unchecked")
    private static KafkaSender<String, String> deadLetters() {
        KafkaSender<String, String> sender = mock(KafkaSender.class);
        SenderResult<Object> sent = mock(SenderResult.class);
        when(sender.send(any(Publisher.class))).thenReturn(Flux.just(sent));
        return sender;
    }

    private static IIdempotencyStore inMemoryStore() {
        java.util.Set<String> seen = java.util.concurrent.ConcurrentHashMap.newKeySet();
        return new IIdempotencyStore() {
            @Override
            public Mono<Boolean> markIfFirst(String key, java.time.Duration ttl) {
                return Mono.just(seen.add(key));
            }

            @Override
            public Mono<Boolean> isMarked(String key) {
                return Mono.just(seen.contains(key));
            }
        };
    }

    @SuppressWarnings("unchecked")
    private ReceiverRecord<String, String> record(long offset, ReceiverOffset ro) {
        ReceiverRecord<String, String> r = mock(ReceiverRecord.class);
        when(r.topic()).thenReturn("accounts.events");
        when(r.partition()).thenReturn(0);
        when(r.offset()).thenReturn(offset);
        when(r.receiverOffset()).thenReturn(ro);
        when(r.headers()).thenReturn(new org.apache.kafka.common.header.internals.RecordHeaders());
        return r;
    }

    private static ReceiverOffset offset() {
        ReceiverOffset ro = mock(ReceiverOffset.class);
        when(ro.topicPartition()).thenReturn(new org.apache.kafka.common.TopicPartition("accounts.events", 0));
        return ro;
    }

    @Test
    void shouldAckAfterSuccessfulProcessing() {
        ReceiverOffset ro = mock(ReceiverOffset.class);
        Function<ReceiverRecord<String, String>, Mono<Void>> processor = rec -> Mono.empty();
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, processor, inMemoryStore(), deadLetters());

        StepVerifier.create(consumer.handleRecord(record(1L, ro))).verifyComplete();

        verify(ro).acknowledge(); // ack solo tras exito (MSG-O-003)
    }

    @Test
    void shouldNotAckWhenDeadLetterPublishFails() {
        ReceiverOffset ro = mock(ReceiverOffset.class);
        ReceiverRecord<String, String> failed = record(2L, ro);
        KafkaSender<String, String> brokenDlt = mock(KafkaSender.class);
        when(brokenDlt.send(any(Publisher.class))).thenReturn(Flux.error(new IllegalStateException("dlt caido")));
        KafkaEventConsumer consumer = new KafkaEventConsumer(
            receiver, rec -> Mono.error(new RuntimeException("boom")), inMemoryStore(), brokenDlt);

        // El error sube para que el stream se resuscriba; sin ack, el registro vuelve.
        StepVerifier.withVirtualTime(() -> consumer.handleRecord(failed))
            .thenAwait(java.time.Duration.ofSeconds(5))
            .expectErrorMessage("dlt caido")
            .verify();

        verify(ro, never()).acknowledge();
    }

    @Test
    void shouldAckOnlyAfterDeadLetteringARecordThatKeepsFailing() {
        ReceiverOffset ro = mock(ReceiverOffset.class);
        ReceiverRecord<String, String> failed = record(2L, ro);
        KafkaSender<String, String> sender = deadLetters();
        int[] attempts = {0};
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, rec -> Mono.fromRunnable(() -> {
            attempts[0]++;
            throw new IllegalStateException("boom");
        }), inMemoryStore(), sender);

        StepVerifier.withVirtualTime(() -> consumer.handleRecord(failed))
            .thenAwait(java.time.Duration.ofSeconds(5))
            .verifyComplete();

        org.junit.jupiter.api.Assertions.assertEquals(4, attempts[0], "un intento y tres reintentos");
        var order = org.mockito.Mockito.inOrder(sender, ro);
        order.verify(sender).send(any(Publisher.class));
        order.verify(ro).acknowledge();
    }

    @Test
    void shouldSkipDuplicateButAck() {
        ReceiverOffset ro = mock(ReceiverOffset.class);
        int[] processed = {0};
        Function<ReceiverRecord<String, String>, Mono<Void>> processor = rec -> {
            processed[0]++;
            return Mono.empty();
        };
        IIdempotencyStore store = inMemoryStore();
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, processor, store, deadLetters());

        StepVerifier.create(consumer.handleRecord(record(3L, ro))).verifyComplete();
        StepVerifier.create(consumer.handleRecord(record(3L, ro))).verifyComplete();

        org.junit.jupiter.api.Assertions.assertEquals(1, processed[0]);
        verify(ro, times(2)).acknowledge(); // ambos hacen ack; el duplicado no reprocesa
    }

    @Test
    void consumeShouldProcessRecordsFromReceiver() {
        ReceiverOffset ro = offset();
        ReceiverRecord<String, String> rec = record(10L, ro); // construir ANTES de stubear receive()
        when(receiver.receive()).thenReturn(reactor.core.publisher.Flux.just(rec));
        Function<ReceiverRecord<String, String>, Mono<Void>> processor = r -> Mono.empty();
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, processor, inMemoryStore(), deadLetters());

        StepVerifier.create(consumer.consume()).verifyComplete();
        verify(ro).acknowledge();
    }

    @Test
    void startAndStopShouldManageSubscription() {
        ReceiverOffset ro = mock(ReceiverOffset.class);
        when(receiver.receive())
            .thenReturn(reactor.core.publisher.Flux.<ReceiverRecord<String, String>>never());
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, rec -> Mono.empty(), inMemoryStore(), deadLetters());

        consumer.start();
        consumer.stop(); // no debe lanzar; dispose de la suscripcion
    }

    @Test
    void failedRecordMustBeProcessedAgainOnRedelivery() {
        ReceiverOffset ro = offset();
        int[] attempts = {0};
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, rec -> Mono.fromRunnable(() -> {
            attempts[0]++;
            throw new IllegalStateException("boom");
        }), inMemoryStore(), deadLetters());
        ReceiverRecord<String, String> failed = record(2L, ro);

        consumer.handleRecord(failed).subscribe();
        consumer.handleRecord(failed).subscribe();

        org.junit.jupiter.api.Assertions.assertEquals(2, attempts[0], "la reentrega se vuelve a procesar");
        verify(ro, never()).acknowledge();
    }

    @Test
    void laterRecordMustNotBeAckedWhileAnEarlierOneIsPending() {
        ReceiverOffset first = offset();
        ReceiverOffset second = offset();
        ReceiverRecord<String, String> failing = record(1L, first);
        ReceiverRecord<String, String> ok = record(2L, second);
        when(receiver.receive()).thenReturn(reactor.core.publisher.Flux.just(failing, ok));
        KafkaEventConsumer consumer = new KafkaEventConsumer(receiver, rec -> rec.offset() == 1L
            ? Mono.error(new IllegalStateException("boom")) : Mono.empty(), inMemoryStore(), deadLetters());

        var subscription = consumer.consume().subscribe();
        subscription.dispose(); // antes de que venzan los reintentos

        verify(second, never()).acknowledge();
    }
}
