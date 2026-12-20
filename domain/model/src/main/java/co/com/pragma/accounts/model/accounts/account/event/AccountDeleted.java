package co.com.pragma.accounts.model.accounts.account.event;

import co.com.pragma.accounts.model.shared.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Se elimino una cuenta. Su tipo estable es el codigo de mensaje ACCOUNT_DELETED. */
public record AccountDeleted(String eventId, Instant occurredAt, String aggregateId) implements DomainEvent {

    public static final String TYPE = "ACCOUNT_DELETED";

    public static AccountDeleted of(String aggregateId, Instant occurredAt) {
        return new AccountDeleted(UUID.randomUUID().toString(), occurredAt, aggregateId);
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
