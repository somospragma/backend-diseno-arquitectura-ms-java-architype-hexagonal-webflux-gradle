package co.com.pragma.accounts.model.accounts.account;

import co.com.pragma.accounts.model.shared.DomainValidation;
import java.util.Locale;

/**
 * Estado de una cuenta. El valor serializado (nombre del enum) coincide con el
 * texto que ya exponia el contrato HTTP ("ACTIVE", "FROZEN"...).
 */
public enum AccountStatus {
    ACTIVE,
    INACTIVE,
    FROZEN,
    CLOSED;

    /** Convierte texto a estado; un valor desconocido es un error de validacion. */
    public static AccountStatus parse(String value) {
        DomainValidation.requireText(value, "status");
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw DomainValidation.invalid("status", "Unknown account status: " + value);
        }
    }
}
