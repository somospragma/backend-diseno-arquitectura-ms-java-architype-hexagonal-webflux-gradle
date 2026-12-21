package co.com.pragma.accounts.model.shared;

import java.util.Collections;
import java.util.Currency;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Codigo de moneda ISO 4217 (3 letras mayusculas). La lista cerrada de codigos
 * es la de la plataforma ({@link Currency#getAvailableCurrencies()}).
 */
public record CurrencyCode(String value) implements ValueObject {

    private static final Map<String, Currency> CURRENCIES = Currency.getAvailableCurrencies().stream()
        .collect(Collectors.toUnmodifiableMap(Currency::getCurrencyCode, Function.identity()));

    public CurrencyCode {
        if (value == null || !CURRENCIES.containsKey(value)) {
            throw DomainValidation.invalid("currency", "Unknown ISO 4217 currency code: " + value);
        }
    }

    public static CurrencyCode of(String value) {
        return new CurrencyCode(value);
    }

    /** Unidades menores ISO 4217 (2 por defecto, 0 para JPY/CLP, 3 para KWD/BHD...). */
    public int minorUnits() {
        return Math.max(0, CURRENCIES.get(value).getDefaultFractionDigits());
    }

    /** Codigos soportados (vista inmutable). */
    public static Set<String> supportedCodes() {
        return Collections.unmodifiableSet(CURRENCIES.keySet());
    }
}
