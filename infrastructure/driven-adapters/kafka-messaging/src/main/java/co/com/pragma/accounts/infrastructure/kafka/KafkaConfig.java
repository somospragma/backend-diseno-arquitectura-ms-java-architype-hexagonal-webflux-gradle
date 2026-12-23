package co.com.pragma.accounts.infrastructure.kafka;

import co.com.pragma.accounts.ports.accounts.IIdempotencyStore;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.util.backoff.FixedBackOff;
import reactor.core.publisher.Mono;

/**
 * Wiring del adapter Kafka (productor + consumidor reactivo). Solo activo con
 * kafka.enabled=true. El consumidor se arranca/detiene con el ciclo de vida del
 * contexto (SmartLifecycle) y hace commit manual (ack tras exito).
 */
@Configuration
@ConditionalOnProperty(prefix = "kafka", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(KafkaProperties.class)
public class KafkaConfig {

    private static final int MAX_POLL_RECORDS = 100;
    /** Los acks llegan desde otro hilo y se atienden entre un poll y el siguiente. */
    private static final long POLL_TIMEOUT_MILLIS = 100;
    private static final long ERROR_BACKOFF_MILLIS = 1000;

    @Bean
    public ProducerFactory<String, String> kafkaProducerFactory(KafkaProperties props) {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, props.bootstrapServers());
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        config.put(ProducerConfig.ACKS_CONFIG, "all");                 // durabilidad
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);    // no duplicar en reintentos
        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    public KafkaTemplate<String, String> kafkaTemplate(ProducerFactory<String, String> producerFactory) {
        return new KafkaTemplate<>(producerFactory);
    }

    @Bean
    public KafkaEventStreamPublisher kafkaEventStreamPublisher(KafkaTemplate<String, String> template,
                                                               KafkaProperties props) {
        return new KafkaEventStreamPublisher(template, props.topic());
    }

    @Bean
    public KafkaEventConsumer kafkaEventConsumer(
            Function<ConsumerRecord<String, String>, Mono<Void>> processor,
            IIdempotencyStore idempotencyStore,
            KafkaTemplate<String, String> template) {
        return new KafkaEventConsumer(processor, idempotencyStore, template);
    }

    @Bean
    public SmartLifecycle kafkaConsumerLifecycle(KafkaEventConsumer consumer, KafkaProperties props) {
        KafkaMessageListenerContainer<String, String> container = listenerContainer(consumer, props);
        return new SmartLifecycle() {
            @Override
            public void start() {
                consumer.start();
                container.start();
            }

            @Override
            public void stop() {
                consumer.drain();
                container.stop();
                consumer.stop();
            }

            @Override
            public boolean isRunning() {
                return container.isRunning();
            }
        };
    }

    static KafkaMessageListenerContainer<String, String> listenerContainer(KafkaEventConsumer consumer,
                                                                           KafkaProperties props) {
        return listenerContainer(consumer, props, Map.of());
    }

    static KafkaMessageListenerContainer<String, String> listenerContainer(KafkaEventConsumer consumer,
                                                                           KafkaProperties props,
                                                                           Map<String, Object> overrides) {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, props.bootstrapServers());
        config.put(ConsumerConfig.GROUP_ID_CONFIG, props.consumerGroup());
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);   // commit manual tras exito
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        config.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, MAX_POLL_RECORDS);
        config.putAll(overrides);

        ContainerProperties containerProperties = new ContainerProperties(props.topic());
        containerProperties.setMessageListener(consumer);
        containerProperties.setConsumerRebalanceListener(consumer);
        containerProperties.setAckMode(ContainerProperties.AckMode.MANUAL);
        // El listener no espera: el contenedor pausa hasta que llega el ack del lote.
        containerProperties.setAsyncAcks(true);
        containerProperties.setPollTimeout(POLL_TIMEOUT_MILLIS);
        KafkaMessageListenerContainer<String, String> container = new KafkaMessageListenerContainer<>(
            new DefaultKafkaConsumerFactory<>(config), containerProperties);
        // Red de seguridad: por defecto Spring se rinde tras unos reintentos y confirma el lote.
        container.setCommonErrorHandler(new DefaultErrorHandler(
            new FixedBackOff(ERROR_BACKOFF_MILLIS, FixedBackOff.UNLIMITED_ATTEMPTS)));
        return container;
    }
}
