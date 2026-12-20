package co.com.pragma.accounts.ports.accounts;

import co.com.pragma.accounts.model.shared.DomainEvent;
import java.util.List;
import reactor.core.publisher.Mono;

/**
 * Puerto de publicacion de eventos de dominio. Los casos de uso entregan aqui
 * los eventos del agregado ({@code aggregate.pullEvents()}) DESPUES de
 * persistirlo. El mapeo evento de dominio -> mensaje vive en infraestructura.
 */
public interface IDomainEventPublisher {
    Mono<Void> publishAll(List<DomainEvent> events);
}
