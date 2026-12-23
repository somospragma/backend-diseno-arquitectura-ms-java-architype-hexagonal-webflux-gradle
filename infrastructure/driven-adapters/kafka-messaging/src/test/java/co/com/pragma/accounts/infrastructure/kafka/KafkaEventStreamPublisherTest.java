package co.com.pragma.accounts.infrastructure.kafka;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import co.com.pragma.accounts.model.exception.TechnicalException;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.support.SendResult;
import reactor.test.StepVerifier;

class KafkaEventStreamPublisherTest {

    @SuppressWarnings("unchecked")
    private final KafkaOperations<String, String> template = mock(KafkaOperations.class);
    private final KafkaEventStreamPublisher publisher =
        new KafkaEventStreamPublisher(template, "accounts.events");

    private AccountEvent event() {
        return new AccountEvent("acc-1", "e-1", "ACCOUNT_CREATED", Instant.now());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldPublishToKafka() {
        when(template.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        StepVerifier.create(publisher.publish(event())).verifyComplete();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldMapFailureToTechnicalException() {
        when(template.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.failedFuture(new RuntimeException("kafka down")));

        StepVerifier.create(publisher.publish(event()))
            .expectError(TechnicalException.class)
            .verify();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldMapAFailureThrownBySendItself() {
        when(template.send(any(ProducerRecord.class)))
            .thenThrow(new IllegalStateException("sin metadata"));

        StepVerifier.create(publisher.publish(event()))
            .expectError(TechnicalException.class)
            .verify();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldNotBlockTheCallerWhileSendWaitsForMetadata() {
        java.util.concurrent.CountDownLatch metadata = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<String> sendThread = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> doneThread = new java.util.concurrent.atomic.AtomicReference<>();
        when(template.send(any(ProducerRecord.class))).thenAnswer(call -> {
            sendThread.set(Thread.currentThread().getName());
            metadata.await();
            return CompletableFuture.completedFuture(mock(SendResult.class));
        });

        var done = publisher.publish(event())
            .doOnSuccess(ignored -> doneThread.set(Thread.currentThread().getName()))
            .subscribeOn(reactor.core.scheduler.Schedulers.parallel())
            .toFuture();

        org.junit.jupiter.api.Assertions.assertFalse(done.isDone());
        metadata.countDown();
        done.orTimeout(5, java.util.concurrent.TimeUnit.SECONDS).join();
        org.junit.jupiter.api.Assertions.assertTrue(sendThread.get().startsWith("boundedElastic"), sendThread.get());
        org.junit.jupiter.api.Assertions.assertTrue(doneThread.get().startsWith("parallel"), doneThread.get());
    }
}
