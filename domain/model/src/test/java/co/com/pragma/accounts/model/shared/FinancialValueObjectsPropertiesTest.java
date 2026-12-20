package co.com.pragma.accounts.model.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.testsupport.DomainGenerators;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Propiedades (jqwik, FIN-O-009 / PBT-03) de los value objects financieros. jqwik
 * hace shrinking automatico y reporta la semilla en cada fallo.
 */
class FinancialValueObjectsPropertiesTest {

    @Provide
    Arbitrary<String> ibanStrings() {
        return DomainGenerators.ibanStrings();
    }

    @Provide
    Arbitrary<MonetaryAmount> amounts() {
        return DomainGenerators.monetaryAmounts();
    }

    @Provide
    Arbitrary<CurrencyCode> currencies() {
        return DomainGenerators.currencies();
    }

    @Property
    void everyGeneratedIbanIsValidAndNormalizationIsIdempotent(@ForAll("ibanStrings") String generated) {
        Iban iban = Iban.of(generated);

        assertEquals(generated, iban.value());
        assertEquals(iban, Iban.of(iban.value()));
        assertEquals(iban, Iban.of(generated.toLowerCase()));
        assertEquals(iban, Iban.of(generated.replaceAll("(.{4})", "$1 ")));
    }

    @Property
    void alteringAnyDigitOfAnIbanInvalidatesIt(
        @ForAll("ibanStrings") String generated,
        @ForAll @IntRange(min = 0, max = 1000) int position,
        @ForAll @IntRange(min = 1, max = 9) int delta) {
        // Se altera UN digito (nunca el pais). Los digitos de control (posiciones 2-3) siempre
        // existen, asi que hay al menos dos candidatos.
        char[] chars = generated.toCharArray();
        List<Integer> digitIndexes = new ArrayList<>();
        for (int i = 2; i < chars.length; i++) {
            if (Character.isDigit(chars[i])) {
                digitIndexes.add(i);
            }
        }
        int index = digitIndexes.get(position % digitIndexes.size());
        chars[index] = (char) ('0' + ((chars[index] - '0') + delta) % 10);
        String altered = new String(chars);

        assertThrows(BusinessException.class, () -> Iban.of(altered));
    }

    @Property
    void monetaryAmountAlwaysHasTheCurrencyScaleAndIsStableWhenRebuilt(@ForAll("amounts") MonetaryAmount amount) {
        assertEquals(amount.currency().minorUnits(), amount.amount().scale());
        assertEquals(amount, new MonetaryAmount(amount.amount(), amount.currency()));
        assertEquals(amount, amount.negate().negate());
        assertEquals(amount.amount().abs(), amount.abs().amount());
        assertTrue(!amount.abs().isNegative());
    }

    @Property
    void monetaryAmountRejectsMoreDecimalsThanTheCurrencyAllows(
        @ForAll("currencies") CurrencyCode currency,
        @ForAll @IntRange(min = 1, max = 9) int lastDigit) {
        int tooManyDecimals = currency.minorUnits() + 1;
        BigDecimal value = new BigDecimal("1").add(new BigDecimal(lastDigit).movePointLeft(tooManyDecimals));

        assertThrows(BusinessException.class, () -> new MonetaryAmount(value, currency));
    }

    @Property
    void plusIsCommutativeAndKeepsCurrency(@ForAll("amounts") MonetaryAmount first) {
        MonetaryAmount second = first.negate();

        assertEquals(first.plus(second), second.plus(first));
        assertEquals(BigDecimal.ZERO.setScale(first.currency().minorUnits()), first.plus(second).amount());
    }

    @Property
    void bicAcceptsEveryWellFormedCode(
        @ForAll("bankCodes") String bank,
        @ForAll("countryCodes") String country,
        @ForAll("locations") String location) {
        Bic bic = Bic.of(bank + country + location);

        assertEquals(bank + country + location, bic.value());
        assertEquals(bic, Bic.of((bank + country + location).toLowerCase()));
    }

    @Provide
    Arbitrary<String> bankCodes() {
        return Arbitraries.strings().withCharRange('A', 'Z').ofLength(4);
    }

    @Provide
    Arbitrary<String> countryCodes() {
        return Arbitraries.strings().withCharRange('A', 'Z').ofLength(2);
    }

    @Provide
    Arbitrary<String> locations() {
        return Arbitraries.strings().withCharRange('A', 'Z').withCharRange('0', '9').ofLength(2)
            .flatMap(base -> Arbitraries.of("", "XXX", "A1B").map(branch -> base + branch));
    }
}
