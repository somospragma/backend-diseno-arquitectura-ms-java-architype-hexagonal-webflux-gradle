package co.com.pragma.accounts.model.shared;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * BIC / SWIFT (ISO 9362): 8 u 11 caracteres. Se normaliza a mayusculas.
 */
public record Bic(String value) implements ValueObject {

    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{4}[A-Z]{2}[A-Z0-9]{2}([A-Z0-9]{3})?$");

    public Bic {
        if (value == null) {
            throw DomainValidation.invalid("bic", "bic must not be null");
        }
        value = value.trim().toUpperCase(Locale.ROOT);
        if (!FORMAT.matcher(value).matches()) {
            throw DomainValidation.invalid("bic", "Invalid BIC");
        }
    }

    public static Bic of(String value) {
        return new Bic(value);
    }
}
