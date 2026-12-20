package co.com.pragma.accounts.model.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.exception.BusinessException;
import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Tests de ejemplo (PBT-10) de los value objects financieros del shared kernel. */
class FinancialValueObjectsTest {

    // --- CurrencyCode ---

    @Test
    void currencyCodeAcceptsIsoCodesAndExposesMinorUnits() {
        assertEquals(2, CurrencyCode.of("USD").minorUnits());
        assertEquals(0, CurrencyCode.of("JPY").minorUnits());
        assertEquals(0, CurrencyCode.of("CLP").minorUnits());
        assertEquals(3, CurrencyCode.of("KWD").minorUnits());
        assertEquals(3, CurrencyCode.of("BHD").minorUnits());
        assertEquals("EUR", CurrencyCode.of("EUR").value());
    }

    @Test
    void currencyCodeRejectsUnknownMalformedAndNull() {
        assertThrows(BusinessException.class, () -> CurrencyCode.of(null));
        assertThrows(BusinessException.class, () -> CurrencyCode.of("usd"));
        assertThrows(BusinessException.class, () -> CurrencyCode.of("US"));
        assertThrows(BusinessException.class, () -> CurrencyCode.of("ZZZ"));
    }

    @Test
    void currencyCodeSupportedCodesAreUnmodifiableAndContainCommonCurrencies() {
        Set<String> codes = CurrencyCode.supportedCodes();

        assertTrue(codes.containsAll(Set.of("USD", "EUR", "COP", "JPY", "GBP")));
        assertThrows(UnsupportedOperationException.class, () -> codes.add("AAA"));
    }

    // --- MonetaryAmount ---

    @Test
    void monetaryAmountNormalizesScaleToMinorUnits() {
        assertEquals(new BigDecimal("10.00"), MonetaryAmount.of(BigDecimal.TEN, "USD").amount());
        assertEquals(new BigDecimal("10"), MonetaryAmount.of(new BigDecimal("10.00"), "JPY").amount());
        assertEquals(new BigDecimal("1.500"), MonetaryAmount.of(new BigDecimal("1.5"), "KWD").amount());
        assertEquals(MonetaryAmount.of(new BigDecimal("10.5"), "USD"), MonetaryAmount.of(new BigDecimal("10.50"), "USD"));
    }

    @Test
    void monetaryAmountAcceptsTrailingZerosBeyondMinorUnits() {
        assertEquals(new BigDecimal("10.50"), MonetaryAmount.of(new BigDecimal("10.5000"), "USD").amount());
    }

    @Test
    void monetaryAmountRejectsTooManyDecimalsAndNulls() {
        assertThrows(BusinessException.class, () -> MonetaryAmount.of(new BigDecimal("10.001"), "USD"));
        assertThrows(BusinessException.class, () -> MonetaryAmount.of(new BigDecimal("1.5"), "JPY"));
        assertThrows(BusinessException.class, () -> MonetaryAmount.of(null, "USD"));
        assertThrows(BusinessException.class, () -> new MonetaryAmount(BigDecimal.ONE, null));
    }

    @Test
    void monetaryAmountSupportsSignAndArithmetic() {
        MonetaryAmount ten = MonetaryAmount.of(BigDecimal.TEN, "USD");

        assertFalse(ten.isNegative());
        assertTrue(ten.negate().isNegative());
        assertEquals(ten, ten.negate().abs());
        assertEquals(MonetaryAmount.of(new BigDecimal("15.25"), "USD"),
            ten.plus(MonetaryAmount.of(new BigDecimal("5.25"), "USD")));
        assertFalse(MonetaryAmount.of(BigDecimal.ZERO, "USD").isNegative());
    }

    @Test
    void monetaryAmountRejectsAddingDifferentCurrencies() {
        MonetaryAmount usd = MonetaryAmount.of(BigDecimal.TEN, "USD");
        MonetaryAmount eur = MonetaryAmount.of(BigDecimal.TEN, "EUR");

        assertThrows(BusinessException.class, () -> usd.plus(eur));
        assertNotEquals(usd, eur);
    }

    // --- Iban ---

    @Test
    void ibanAcceptsKnownValidExamplesAndNormalizes() {
        assertEquals("GB82WEST12345698765432", Iban.of("GB82 WEST 1234 5698 7654 32").value());
        assertEquals("DE89370400440532013000", Iban.of("de89370400440532013000").value());
        assertEquals("ES9121000418450200051332", Iban.of(" ES91 2100 0418 4502 0005 1332 ").value());
        assertEquals("GB", Iban.of("GB82WEST12345698765432").countryCode());
    }

    @Test
    void ibanRejectsBadChecksumFormatLengthAndNull() {
        assertThrows(BusinessException.class, () -> Iban.of(null));
        assertThrows(BusinessException.class, () -> Iban.of("GB83WEST12345698765432")); // digito de control
        assertThrows(BusinessException.class, () -> Iban.of("GB82WEST1234569876543")); // un caracter menos
        assertThrows(BusinessException.class, () -> Iban.of("1282WEST12345698765432")); // pais no alfabetico
        assertThrows(BusinessException.class, () -> Iban.of("GBXXWEST12345698765432")); // control no numerico
        assertThrows(BusinessException.class, () -> Iban.of("GB82WEST1234569876543!")); // simbolo
        assertThrows(BusinessException.class, () -> Iban.of("GB82 WEST")); // demasiado corto
        assertThrows(BusinessException.class, () -> Iban.of("GB82" + "A".repeat(31))); // 35 caracteres
    }

    @Test
    void ibanAcceptsMinAndMaxLengths() {
        String shortBban = "A".repeat(11);
        String longBban = "A".repeat(30);

        assertEquals(15, Iban.of("GB" + Iban.computeCheckDigits("GB", shortBban) + shortBban).value().length());
        assertEquals(34, Iban.of("GB" + Iban.computeCheckDigits("GB", longBban) + longBban).value().length());
    }

    @Test
    void ibanComputesCheckDigitsAndPadsSingleDigitValues() {
        assertEquals("82", Iban.computeCheckDigits("GB", "WEST12345698765432"));
        // El digito de control siempre tiene 2 caracteres (se rellena con cero si es < 10).
        String bban = "A00000000000";
        String check = Iban.computeCheckDigits("AA", bban);
        assertEquals(2, check.length());
        assertEquals("AA" + check + bban, Iban.of("AA" + check + bban).value());
    }

    @Test
    void ibanToStringIsMasked() {
        String text = Iban.of("GB82WEST12345698765432").toString();

        assertEquals("Iban[GB****5432]", text);
        assertFalse(text.contains("WEST"));
    }

    // --- Bic ---

    @Test
    void bicAcceptsEightAndElevenCharactersAndNormalizes() {
        assertEquals("DEUTDEFF", Bic.of("deutdeff").value());
        assertEquals("DEUTDEFF500", Bic.of(" DEUTDEFF500 ").value());
        assertEquals("BCOLCOBM", Bic.of("BCOLCOBM").value());
    }

    @Test
    void bicRejectsInvalidValues() {
        assertThrows(BusinessException.class, () -> Bic.of(null));
        assertThrows(BusinessException.class, () -> Bic.of("DEUT"));
        assertThrows(BusinessException.class, () -> Bic.of("DEUTDEFF50")); // 10 caracteres
        assertThrows(BusinessException.class, () -> Bic.of("1EUTDEFF")); // banco con digito
        assertThrows(BusinessException.class, () -> Bic.of("DEUT1EFF")); // pais con digito
        assertThrows(BusinessException.class, () -> Bic.of("DEUTDEFF5000")); // 12 caracteres
    }
}
