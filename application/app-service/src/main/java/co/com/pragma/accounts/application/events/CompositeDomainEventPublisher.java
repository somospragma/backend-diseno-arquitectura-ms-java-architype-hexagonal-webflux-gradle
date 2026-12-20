package co.com.pragma.accounts.application.events;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import co.com.pragma.accounts.model.shared.DomainEvent;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.util.List;
import java.util.function.Function;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Adaptador del puerto {@link IDomainEventPublisher}: traduce cada evento de
 * dominio al mensaje {@link AccountEvent} (mismo esquema que ya publican los
 * adaptadores SQS/SNS/Kafka) y lo entrega, en orden, a cada salida habilitada.
 * Sin salidas habilitadas no hace nada (los adaptadores son opt-in por config).
 *
 * <p>Brecha conocida (MSG-BP-005): no hay outbox transaccional. Los casos de uso
 * llaman a este puerto DESPUES de guardar con exito; si la publicacion falla, el
 * agregado ya esta persistido y el error se propaga al llamador.
 */
public class CompositeDomainEventPublisher implements IDomainEventPublisher {

    private final List<Function<AccountEvent, Mono<Void>>> outputs;

    public CompositeDomainEventPublisher(List<Function<AccountEvent, Mono<Void>>> outputs) {
        this.outputs = List.copyOf(outputs);
    }

    @Override
    public Mono<Void> publishAll(List<DomainEvent> events) {
        if (events.isEmpty() || outputs.isEmpty()) {
            return Mono.empty();
        }
        return Flux.fromIterable(events)
            .map(CompositeDomainEventPublisher::toMessage)
            .concatMap(message -> Flux.fromIterable(outputs)
                .concatMap(output -> output.apply(message))
                .then())
            .then();
    }

    /** Evento de dominio -> mensaje: mismos campos que el esquema de mensajes publicado. */
    static AccountEvent toMessage(DomainEvent event) {
        return new AccountEvent(event.aggregateId(), event.eventId(), event.type(), event.occurredAt());
    }
}
