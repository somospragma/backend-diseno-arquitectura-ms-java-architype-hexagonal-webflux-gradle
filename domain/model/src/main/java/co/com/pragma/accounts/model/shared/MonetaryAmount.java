package co.com.pragma.accounts.model.shared;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Importe decimal con su moneda. La escala maxima es la de la moneda (minor
 * units ISO 4217) y el importe se normaliza a esa escala. Puede ser negativo
 * (p. ej. saldo deudor).
 */
public record MonetaryAmount(BigDecimal amount, CurrencyCode currency) implements ValueObject {

    public MonetaryAmount {
        if (amount == null) {
            throw DomainValidation.invalid("amount", "amount must not be null");
        }
        if (currency == null) {
            throw DomainValidation.invalid("currency", "currency must not be null");
        }
        int minorUnits = currency.minorUnits();
        if (amount.stripTrailingZeros().scale() > minorUnits) {
            throw DomainValidation.invalid("amount",
                "amount has more than " + minorUnits + " decimals for " + currency.value());
        }
        amount = amount.setScale(minorUnits, RoundingMode.UNNECESSARY);
    }

    public static MonetaryAmount of(BigDecimal amount, String currencyCode) {
        return new MonetaryAmount(amount, CurrencyCode.of(currencyCode));
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public MonetaryAmount abs() {
        return new MonetaryAmount(amount.abs(), currency);
    }

    public MonetaryAmount negate() {
        return new MonetaryAmount(amount.negate(), currency);
    }

    public MonetaryAmount plus(MonetaryAmount other) {
        if (!currency.equals(other.currency)) {
            throw DomainValidation.invalid("currency",
                "cannot add " + other.currency.value() + " to " + currency.value());
        }
        return new MonetaryAmount(amount.add(other.amount), currency);
    }
}
