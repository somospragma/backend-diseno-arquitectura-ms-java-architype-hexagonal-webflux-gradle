package co.com.pragma.accounts.ports.accounts;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import reactor.core.publisher.Mono;

/** Puerto de salida para publicar eventos de dominio. */
public interface IEventPublisher {
    Mono<Void> publish(AccountEvent event);
}
