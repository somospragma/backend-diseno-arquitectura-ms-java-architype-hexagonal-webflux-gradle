package co.com.pragma.accounts.model.accounts.account;

import co.com.pragma.accounts.model.shared.DomainValidation;
import co.com.pragma.accounts.model.shared.ValueObject;
import java.math.BigDecimal;

/**
 * Saldo de una cuenta: importe no negativo con maximo 2 decimales. La igualdad
 * es numerica (10 == 10.00).
 */
public record Money(BigDecimal amount) implements ValueObject {

    static final int MAX_SCALE = 2;

    public Money {
        if (amount == null) {
            throw DomainValidation.invalid("balance", "balance must not be null");
        }
        if (amount.signum() < 0) {
            throw DomainValidation.invalid("balance", "balance must not be negative");
        }
        if (amount.stripTrailingZeros().scale() > MAX_SCALE) {
            throw DomainValidation.invalid("balance", "balance must have at most " + MAX_SCALE + " decimals");
        }
    }

    public static Money of(BigDecimal amount) {
        return new Money(amount);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Money money && amount.compareTo(money.amount) == 0;
    }

    @Override
    public int hashCode() {
        return amount.stripTrailingZeros().hashCode();
    }
}
