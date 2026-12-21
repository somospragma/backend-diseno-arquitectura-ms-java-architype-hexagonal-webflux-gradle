package co.com.pragma.accounts.model.shared;

import java.time.Instant;

/**
 * Evento de dominio: hecho de negocio ya ocurrido, inmutable. El {@code type}
 * es un codigo estable (contrato de mensajes) y {@code schemaVersion} versiona
 * su esquema.
 */
public interface DomainEvent {

    String eventId();

    Instant occurredAt();

    String aggregateId();

    String type();

    int schemaVersion();
}
