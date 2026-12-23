package co.com.pragma.accounts.infrastructure.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import co.com.pragma.accounts.ports.accounts.IIdempotencyStore;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

/** Contrato del consumidor y del productor contra un broker embebido. */
class KafkaEventConsumerBrokerTest {

    private static final int PARTITIONS = 3;
    private static EmbeddedKafkaBroker broker;
    private static Admin admin;

    private final List<Running> running = new ArrayList<>();
    private KafkaProperties props;
    private ProducerFactory<String, String> producerFactory;
    private KafkaTemplate<String, String> template;

    @BeforeAll
    static void startBroker() {
        broker = new EmbeddedKafkaKraftBroker(1, PARTITIONS);
        broker.afterPropertiesSet();
        admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString()));
    }

    @AfterAll
    static void stopBroker() {
        admin.close(Duration.ofSeconds(5));
        broker.destroy();
    }

    @BeforeEach
    void createTopics() throws Exception {
        String topic = "events-" + UUID.randomUUID();
        admin.createTopics(List.of(new NewTopic(topic, PARTITIONS, (short) 1),
            new NewTopic(topic + ".DLT", PARTITIONS, (short) 1))).all().get();
        props = new KafkaProperties(broker.getBrokersAsString(), topic, "group-" + UUID.randomUUID());
        KafkaConfig config = new KafkaConfig();
        producerFactory = config.kafkaProducerFactory(props);
        template = config.kafkaTemplate(producerFactory);
    }

    @AfterEach
    void stopConsumers() {
        running.forEach(Running::crash);
        ((org.springframework.kafka.core.DefaultKafkaProducerFactory<String, String>) producerFactory).destroy();
    }

    @Test
    void processesAPartitionInOrderAndPartitionsInParallel() {
        List<List<Integer>> seen = List.of(new CopyOnWriteArrayList<>(), new CopyOnWriteArrayList<>(),
            new CopyOnWriteArrayList<>());
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        publish(PARTITIONS, 20);

        start(record -> Mono.defer(() -> {
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            // cuanto antes el registro, mas tarda: si hubiera concurrencia se desordena.
            return Mono.delay(Duration.ofMillis(20 - Integer.parseInt(record.value())))
                .doOnNext(tick -> {
                    seen.get(record.partition()).add(Integer.parseInt(record.value()));
                    active.decrementAndGet();
                })
                .then();
        }), Map.of());

        await(() -> committed() == 60);
        List<Integer> expected = java.util.stream.IntStream.range(0, 20).boxed().toList();
        seen.forEach(partition -> assertEquals(expected, partition));
        assertTrue(peak.get() > 1, "las particiones se procesan en paralelo");
        assertTrue(peak.get() <= PARTITIONS, "nunca dos registros de la misma particion a la vez");
    }

    @Test
    void doesNotCommitBeforeProcessingAndKeepsPollingWhileItWaits() {
        Sinks.Empty<Void> gate = Sinks.empty();
        AtomicInteger started = new AtomicInteger();
        publish(PARTITIONS, 2);

        // max.poll.interval de 3 s y un lote que tarda 8 s: sin poll habria rebalanceo.
        Running slow = start(record -> gate.asMono().doOnSubscribe(subscription -> started.incrementAndGet()),
            Map.of(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG, 3000,
                ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 2));

        await(() -> started.get() > 0);
        sleep(8000);
        assertEquals(0, committed(), "nada confirmado mientras se procesa");
        assertEquals(1, slow.consumer().pendingBatches(), "en pausa: no llegan mas lotes");
        int startedWhileWaiting = started.get();
        gate.tryEmitEmpty();

        await(() -> committed() == 6);
        sleep(1000);
        assertEquals(6, started.get(), "cada registro se proceso una sola vez");
        assertTrue(startedWhileWaiting <= 2);
    }

    @Test
    void redeliversWhatWasInFlightWhenTheConsumerDies() {
        publish(1, 5);
        AtomicInteger hanging = new AtomicInteger();
        Running dying = start(record -> Mono.never().then()
            .doOnSubscribe(subscription -> hanging.incrementAndGet()), Map.of());
        await(() -> hanging.get() > 0);
        dying.crash();
        assertEquals(0, committed());

        List<String> again = new CopyOnWriteArrayList<>();
        start(record -> Mono.fromRunnable(() -> again.add(record.value())), Map.of());

        await(() -> committed() == 5);
        assertEquals(List.of("0", "1", "2", "3", "4"), again);
    }

    @Test
    void finishesAndCommitsTheBatchInFlightOnShutdown() {
        publish(PARTITIONS, 3);
        AtomicInteger processed = new AtomicInteger();
        Running consumer = start(record -> Mono.delay(Duration.ofMillis(500))
            .doOnNext(tick -> processed.incrementAndGet()).then(), Map.of());
        await(() -> processed.get() > 0);

        consumer.stop();

        assertEquals(9, processed.get());
        assertEquals(9, committed());
    }

    @Test
    void sendsAPoisonRecordToTheDeadLetterTopicAndGoesOn() {
        send(new ProducerRecord<>(props.topic(), 0, "acc-0", "ok-1"));
        ProducerRecord<String, String> poison = new ProducerRecord<>(props.topic(), 0, "acc-0", "{not json");
        poison.headers().add("eventType", "X".getBytes(StandardCharsets.UTF_8));
        send(poison);
        send(new ProducerRecord<>(props.topic(), 0, "acc-0", "ok-2"));
        List<String> ok = new CopyOnWriteArrayList<>();
        AtomicInteger attempts = new AtomicInteger();

        start(record -> Mono.fromRunnable(() -> {
            if (record.value().startsWith("{not")) {
                attempts.incrementAndGet();
                throw new IllegalArgumentException("ilegible");
            }
            ok.add(record.value());
        }), Map.of());

        await(() -> committed() == 3);
        assertEquals(4, attempts.get());
        assertEquals(List.of("ok-1", "ok-2"), ok);
        List<ConsumerRecord<byte[], byte[]>> dead = read(props.topic() + ".DLT", 1);
        assertEquals("{not json", new String(dead.getFirst().value()));
        assertEquals("acc-0", new String(dead.getFirst().key()));
        assertEquals("X", new String(dead.getFirst().headers().lastHeader("eventType").value()));
        assertEquals("1", new String(dead.getFirst().headers().lastHeader("x-original-offset").value()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void doesNotCommitWhileTheDeadLetterTopicFailsAndRedeliversAfterARestart() {
        publish(1, 3);
        AtomicBoolean deadLetterDown = new AtomicBoolean(true);
        AtomicInteger deadLetterAttempts = new AtomicInteger();
        KafkaOperations<String, String> flaky = org.mockito.Mockito.mock(KafkaOperations.class);
        org.mockito.Mockito.when(flaky.send(org.mockito.ArgumentMatchers.any(ProducerRecord.class)))
            .thenAnswer(call -> {
                deadLetterAttempts.incrementAndGet();
                return deadLetterDown.get()
                    ? CompletableFuture.failedFuture(new IllegalStateException("dlt caido"))
                    : template.send((ProducerRecord<String, String>) call.getArgument(0));
            });
        Function<ConsumerRecord<String, String>, Mono<Void>> failsOnOne = record -> record.value().equals("1")
            ? Mono.error(new IllegalStateException("boom")) : Mono.empty();

        Running first = start(failsOnOne, inMemoryStore(), flaky, Map.of());
        await(() -> deadLetterAttempts.get() >= 2);
        assertEquals(0, committed(), "con el DLT caido no se confirma");
        first.crash();

        start(failsOnOne, inMemoryStore(), flaky, Map.of());
        int before = deadLetterAttempts.get();
        await(() -> deadLetterAttempts.get() > before);
        assertEquals(0, committed());
        deadLetterDown.set(false);

        await(() -> committed() == 3);
        assertEquals("1", new String(read(props.topic() + ".DLT", 1).getFirst().value()));
    }

    @Test
    void losesNothingWhenAnotherMemberJoinsAndLeaves() {
        publish(PARTITIONS, 40);
        Map<String, AtomicInteger> processed = new ConcurrentHashMap<>();
        IIdempotencyStore shared = inMemoryStore();
        Function<ConsumerRecord<String, String>, Mono<Void>> slow = record -> Mono.delay(Duration.ofMillis(40))
            .doOnNext(tick -> processed
                .computeIfAbsent(record.partition() + ":" + record.offset(), key -> new AtomicInteger())
                .incrementAndGet())
            .then();
        Map<String, Object> small = Map.of(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 10);

        start(slow, shared, template, small);
        await(() -> processed.size() > 10);
        AtomicInteger bySecond = new AtomicInteger();
        Running second = start(record -> slow.apply(record).doOnSuccess(done -> bySecond.incrementAndGet()),
            shared, template, small);
        sleep(5000);
        publish(PARTITIONS, 40, 40);
        sleep(1000);
        second.stop();

        await(() -> committed() == 240);
        assertEquals(240, processed.size(), "ningun registro se pierde");
        assertTrue(bySecond.get() > 0, "el segundo miembro recibio particiones");
        long repeated = processed.values().stream().filter(count -> count.get() > 1).count();
        System.out.println("registros repetidos en el rebalanceo: " + repeated);
    }

    @Test
    void neverSkipsABatchIfTheListenerItselfFails() {
        publish(1, 2);
        AtomicInteger deliveries = new AtomicInteger();
        KafkaEventConsumer broken = new KafkaEventConsumer(record -> Mono.empty(), inMemoryStore(), template) {
            @Override
            public void onMessage(List<ConsumerRecord<String, String>> records,
                                  org.springframework.kafka.support.Acknowledgment acknowledgment) {
                deliveries.incrementAndGet();
                throw new IllegalStateException("fallo del listener");
            }
        };
        KafkaMessageListenerContainer<String, String> container =
            KafkaConfig.listenerContainer(broken, props, Map.of());
        broken.start();
        container.start();
        running.add(new Running(broken, container));

        await(() -> deliveries.get() >= 12);
        assertEquals(0, committed());
    }

    @Test
    void springWiringConsumesAndStopsWithTheContext() {
        publish(1, 3);
        List<String> seen = new CopyOnWriteArrayList<>();
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                new org.springframework.core.env.MapPropertySource("test", Map.of(
                    "kafka.enabled", "true",
                    "kafka.bootstrap-servers", props.bootstrapServers(),
                    "kafka.topic", props.topic(),
                    "kafka.consumer-group", props.consumerGroup())));
            context.registerBean("processor", Function.class,
                () -> (Function<ConsumerRecord<String, String>, Mono<Void>>)
                    record -> Mono.fromRunnable(() -> seen.add(record.value())));
            context.registerBean(IIdempotencyStore.class, KafkaEventConsumerBrokerTest::inMemoryStore);
            context.register(KafkaConfig.class);
            context.refresh();

            await(() -> committed() == 3);
            assertTrue(context.getBean("kafkaConsumerLifecycle",
                org.springframework.context.SmartLifecycle.class).isRunning());
        }
        assertEquals(List.of("0", "1", "2"), seen);
    }

    @Test
    void keepsTheWireFormatOfTheEvent() {
        AccountEvent event = new AccountEvent("acc-1", "e-1", "ACCOUNT_CREATED",
            Instant.parse("2026-01-02T03:04:05Z"));

        new KafkaEventStreamPublisher(template, props.topic()).publish(event).block(Duration.ofSeconds(30));

        ConsumerRecord<byte[], byte[]> sent = read(props.topic(), 1).getFirst();
        assertEquals("acc-1", new String(sent.key()));
        assertEquals("{\"schemaVersion\":\"1\",\"accountId\":\"acc-1\",\"eventId\":\"e-1\","
            + "\"type\":\"ACCOUNT_CREATED\",\"occurredAt\":\"2026-01-02T03:04:05Z\"}", new String(sent.value()));
        List<String> headers = new ArrayList<>();
        sent.headers().forEach(header -> headers.add(header.key() + "=" + new String(header.value())));
        assertEquals(List.of("schemaVersion=1", "eventType=ACCOUNT_CREATED"), headers);
    }

    // ---------------------------------------------------------------- apoyo

    private record Running(KafkaEventConsumer consumer, KafkaMessageListenerContainer<String, String> container) {

        void stop() {
            consumer.drain();
            container.stop();
            consumer.stop();
        }

        /** Sin esperar al lote en curso, como una caida del proceso. */
        void crash() {
            consumer.stop();
            container.stop();
        }
    }

    private Running start(Function<ConsumerRecord<String, String>, Mono<Void>> processor,
                          Map<String, Object> overrides) {
        return start(processor, inMemoryStore(), template, overrides);
    }

    private Running start(Function<ConsumerRecord<String, String>, Mono<Void>> processor,
                          IIdempotencyStore store,
                          KafkaOperations<String, String> deadLetters,
                          Map<String, Object> overrides) {
        KafkaEventConsumer consumer =
            new KafkaEventConsumer(processor, store, deadLetters, Duration.ofSeconds(10));
        KafkaMessageListenerContainer<String, String> container =
            KafkaConfig.listenerContainer(consumer, props, overrides);
        consumer.start();
        container.start();
        Running started = new Running(consumer, container);
        running.add(started);
        return started;
    }

    private void publish(int partitions, int perPartition) {
        publish(partitions, perPartition, 0);
    }

    private void publish(int partitions, int perPartition, int from) {
        for (int partition = 0; partition < partitions; partition++) {
            for (int i = from; i < from + perPartition; i++) {
                send(new ProducerRecord<>(props.topic(), partition, "acc-" + partition, String.valueOf(i)));
            }
        }
    }

    private void send(ProducerRecord<String, String> record) {
        template.send(record).join();
    }

    private long committed() {
        try {
            return admin.listConsumerGroupOffsets(props.consumerGroup())
                .partitionsToOffsetAndMetadata().get().entrySet().stream()
                .filter(entry -> entry.getKey().topic().equals(props.topic()) && entry.getValue() != null)
                .mapToLong(entry -> entry.getValue().offset())
                .sum();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<ConsumerRecord<byte[], byte[]>> read(String topic, int expected) {
        var config = Map.<String, Object>of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, props.bootstrapServers());
        var deserializer = new org.apache.kafka.common.serialization.ByteArrayDeserializer();
        try (var consumer = new KafkaConsumer<>(config, deserializer, deserializer)) {
            List<TopicPartition> partitions = java.util.stream.IntStream.range(0, PARTITIONS)
                .mapToObj(partition -> new TopicPartition(topic, partition)).toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            List<ConsumerRecord<byte[], byte[]>> records = new ArrayList<>();
            await(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
                return records.size() >= expected;
            });
            return records;
        }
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

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "la condicion no se cumplio en 60 s");
            sleep(100);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
