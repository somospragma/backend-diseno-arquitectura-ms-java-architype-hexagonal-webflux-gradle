package co.com.pragma.accounts.ports.accounts;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import reactor.core.publisher.Mono;

/**
 * Puerto de salida para publicar eventos en un stream (Kafka). La clave de
 * particion preserva el orden por agregado (accountId).
 */
public interface IEventStreamPublisher {
    Mono<Void> publish(AccountEvent event);
}
