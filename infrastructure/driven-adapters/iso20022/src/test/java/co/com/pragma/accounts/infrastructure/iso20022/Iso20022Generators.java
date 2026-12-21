package co.com.pragma.accounts.infrastructure.iso20022;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.shared.CurrencyCode;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;

/**
 * Generadores de dominio validos para las propiedades del adaptador (PBT-07): IBAN con
 * digitos de control (mod 97), monedas ISO 4217 e importes con la escala de la moneda.
 * Los importes se acotan a 14 digitos enteros-decimales para respetar totalDigits=18 del XSD.
 * Las versiones de camt.053 se generan para que cada propiedad cubra v13 y v08.
 */
final class Iso20022Generators {

    private Iso20022Generators() {
    }

    static Arbitrary<Camt053Version> versions() {
        return Arbitraries.of(Camt053Version.values());
    }

    static Arbitrary<Iban> ibans() {
        Arbitrary<String> country = Arbitraries.strings().withCharRange('A', 'Z').ofLength(2);
        Arbitrary<String> bban = Arbitraries.strings()
            .withCharRange('A', 'Z').withCharRange('0', '9').ofMinLength(11).ofMaxLength(30);
        return Combinators.combine(country, bban)
            .as((c, b) -> Iban.of(c + Iban.computeCheckDigits(c, b) + b));
    }

    static Arbitrary<CurrencyCode> currencies() {
        List<String> codes = new ArrayList<>(CurrencyCode.supportedCodes());
        Collections.sort(codes);
        return Arbitraries.of(codes).map(CurrencyCode::of);
    }

    static Arbitrary<MonetaryAmount> amounts() {
        BigInteger limit = BigInteger.TEN.pow(14);
        return Combinators.combine(currencies(), Arbitraries.bigIntegers().between(limit.negate(), limit))
            .as((currency, unscaled) -> new MonetaryAmount(new BigDecimal(unscaled, currency.minorUnits()), currency));
    }

    static Arbitrary<LocalDate> dates() {
        return Arbitraries.integers().between(2000, 2099).flatMap(year ->
            Arbitraries.integers().between(1, 12).flatMap(month ->
                Arbitraries.integers().between(1, 28).map(day -> LocalDate.of(year, month, day))));
    }

    static Arbitrary<BalanceStatement> statements() {
        return Combinators.combine(ibans(), amounts(), dates()).as(BalanceStatement::new);
    }
}
