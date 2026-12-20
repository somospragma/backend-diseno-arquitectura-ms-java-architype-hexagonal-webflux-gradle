package co.com.pragma.accounts.model.accounts.account;

import co.com.pragma.accounts.model.shared.DomainValidation;
import co.com.pragma.accounts.model.shared.ValueObject;
import java.util.regex.Pattern;

/**
 * Correo electronico (PII). Valida un formato minimo usuario@dominio y un
 * maximo de 254 caracteres (RFC 5321). Su toString no revela el valor.
 */
public record EmailAddress(String value) implements ValueObject {

    static final int MAX_LENGTH = 254;
    private static final Pattern FORMAT = Pattern.compile("^[^@\\s]+@[^@\\s]+$");

    public EmailAddress {
        DomainValidation.requireText(value, "email");
        if (value.length() > MAX_LENGTH || !FORMAT.matcher(value).matches()) {
            throw DomainValidation.invalid("email", "Invalid email address");
        }
    }

    public static EmailAddress of(String value) {
        return new EmailAddress(value);
    }

    @Override
    public String toString() {
        return "EmailAddress[****]";
    }
}
