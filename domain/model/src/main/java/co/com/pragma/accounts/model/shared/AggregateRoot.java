package co.com.pragma.accounts.model.shared;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Raiz de agregado. Acumula los eventos de dominio que producen sus metodos de
 * negocio; el caso de uso los entrega al puerto de publicacion con
 * {@link #pullEvents()} DESPUES de persistir el agregado. Es sincrono y puro
 * (sin Reactor ni framework).
 */
public abstract class AggregateRoot<ID> extends Entity<ID> {

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    protected AggregateRoot(ID id) {
        super(id);
    }

    protected void registerEvent(DomainEvent event) {
        domainEvents.add(Objects.requireNonNull(event, "event"));
    }

    /** Devuelve una copia inmutable de los eventos pendientes y limpia la lista. */
    public List<DomainEvent> pullEvents() {
        List<DomainEvent> pending = List.copyOf(domainEvents);
        domainEvents.clear();
        return pending;
    }
}
