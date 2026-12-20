package co.com.pragma.accounts.application.config;

import co.com.pragma.accounts.application.events.CompositeDomainEventPublisher;
import co.com.pragma.accounts.model.accounts.AccountEvent;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import co.com.pragma.accounts.ports.accounts.IEventPublisher;
import co.com.pragma.accounts.ports.accounts.IEventStreamPublisher;
import co.com.pragma.accounts.ports.accounts.INotificationPublisher;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * Wiring de eventos de dominio y reloj. Las salidas (SQS, SNS, Kafka) son opt-in
 * por configuracion: solo se usan las que estan habilitadas.
 */
@Configuration
public class DomainEventsConfig {

    @Bean
    @ConditionalOnMissingBean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public IDomainEventPublisher domainEventPublisher(
        ObjectProvider<IEventPublisher> queue,
        ObjectProvider<INotificationPublisher> notifications,
        ObjectProvider<IEventStreamPublisher> stream) {
        List<Function<AccountEvent, Mono<Void>>> outputs = new ArrayList<>();
        queue.ifAvailable(publisher -> outputs.add(publisher::publish));
        notifications.ifAvailable(publisher -> outputs.add(publisher::notify));
        stream.ifAvailable(publisher -> outputs.add(publisher::publish));
        return new CompositeDomainEventPublisher(outputs);
    }
}
