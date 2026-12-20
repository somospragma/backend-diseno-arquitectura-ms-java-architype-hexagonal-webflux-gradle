package co.com.pragma.accounts.model.accounts.account;

import co.com.pragma.accounts.model.shared.DomainValidation;
import co.com.pragma.accounts.model.shared.ValueObject;
import java.util.UUID;

/**
 * Identidad del agregado Account. Los demas agregados y servicios externos
 * referencian la cuenta SOLO por este id (nunca por el agregado).
 */
public record AccountId(String value) implements ValueObject {

    public AccountId {
        DomainValidation.requireText(value, "id");
    }

    public static AccountId of(String value) {
        return new AccountId(value);
    }

    /** Genera un id nuevo (UUID v4) para una cuenta que se abre. */
    public static AccountId generate() {
        return new AccountId(UUID.randomUUID().toString());
    }
}
