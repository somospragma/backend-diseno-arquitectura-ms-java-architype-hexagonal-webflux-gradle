package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.accounts.account.event.AccountUpdated;
import co.com.pragma.accounts.model.shared.DomainEvent;
import java.util.List;
import java.util.Optional;

/**
 * Mapeo de eventos de dominio a canales AsyncAPI BIAN v14 del CR CurrentAccountFacility:
 * AccountOpened -&gt; {@code CurrentAccountFacility/Created}, AccountUpdated -&gt;
 * {@code CurrentAccountFacility/Updated}. Otros eventos (p. ej. AccountDeleted) no tienen
 * canal BIAN.
 */
public final class BianEventMapper {

    public static final String CREATED_CHANNEL = "CurrentAccountFacility/Created";
    public static final String UPDATED_CHANNEL = "CurrentAccountFacility/Updated";
    public static final List<String> CHANNELS = List.of(CREATED_CHANNEL, UPDATED_CHANNEL);

    private BianEventMapper() {
    }

    public static Optional<String> channelFor(DomainEvent event) {
        return switch (event.type()) {
            case AccountOpened.TYPE -> Optional.of(CREATED_CHANNEL);
            case AccountUpdated.TYPE -> Optional.of(UPDATED_CHANNEL);
            default -> Optional.empty();
        };
    }
}
