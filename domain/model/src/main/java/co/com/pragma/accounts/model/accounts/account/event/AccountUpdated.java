package co.com.pragma.accounts.model.accounts.account.event;

import co.com.pragma.accounts.model.shared.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Se modifico una cuenta (reemplazo, parche o cambio de estado). Tipo estable: ACCOUNT_UPDATED. */
public record AccountUpdated(String eventId, Instant occurredAt, String aggregateId) implements DomainEvent {

    public static final String TYPE = "ACCOUNT_UPDATED";

    public static AccountUpdated of(String aggregateId, Instant occurredAt) {
        return new AccountUpdated(UUID.randomUUID().toString(), occurredAt, aggregateId);
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public int schemaVersion() {
        return 1;
    }
}
