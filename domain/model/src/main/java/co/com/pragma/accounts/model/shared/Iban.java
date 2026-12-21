package co.com.pragma.accounts.model.shared;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * IBAN (ISO 13616): se normaliza (sin espacios, mayusculas), debe tener entre
 * 15 y 34 caracteres, pais de 2 letras, 2 digitos de control y superar la
 * verificacion modulo 97 == 1. Su toString lo enmascara (dato financiero).
 */
public record Iban(String value) implements ValueObject {

    private static final Pattern FORMAT = Pattern.compile("^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$");

    public Iban {
        if (value == null) {
            throw DomainValidation.invalid("iban", "iban must not be null");
        }
        value = value.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (!FORMAT.matcher(value).matches() || mod97(value.substring(4) + value.substring(0, 4)) != 1) {
            throw DomainValidation.invalid("iban", "Invalid IBAN");
        }
    }

    public static Iban of(String value) {
        return new Iban(value);
    }

    public String countryCode() {
        return value.substring(0, 2);
    }

    /**
     * Calcula los 2 digitos de control de un IBAN a partir del pais y del BBAN
     * (util para construir IBAN validos en tests y fixtures).
     */
    public static String computeCheckDigits(String countryCode, String bban) {
        int check = 98 - mod97(bban + countryCode + "00");
        return check < 10 ? "0" + check : Integer.toString(check);
    }

    private static int mod97(String rearranged) {
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            int digit = Character.digit(rearranged.charAt(i), 36);
            remainder = digit < 10 ? (remainder * 10 + digit) % 97 : (remainder * 100 + digit) % 97;
        }
        return remainder;
    }

    @Override
    public String toString() {
        return "Iban[" + value.substring(0, 2) + "****" + value.substring(value.length() - 4) + "]";
    }
}
