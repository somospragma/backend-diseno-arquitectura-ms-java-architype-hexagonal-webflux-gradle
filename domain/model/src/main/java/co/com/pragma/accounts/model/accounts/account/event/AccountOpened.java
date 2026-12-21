package co.com.pragma.accounts.model.accounts.account.event;

import co.com.pragma.accounts.model.shared.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Se abrio una cuenta. Su tipo estable es el codigo de mensaje ACCOUNT_CREATED. */
public record AccountOpened(String eventId, Instant occurredAt, String aggregateId) implements DomainEvent {

    public static final String TYPE = "ACCOUNT_CREATED";

    public static AccountOpened of(String aggregateId, Instant occurredAt) {
        return new AccountOpened(UUID.randomUUID().toString(), occurredAt, aggregateId);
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
