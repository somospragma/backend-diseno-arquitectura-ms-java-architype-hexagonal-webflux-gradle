package co.com.pragma.accounts.model.testsupport;

import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.shared.CurrencyCode;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;

/**
 * Generadores jqwik de dominio reutilizables (PBT-07): producen valores validos
 * del dominio (IBAN con digitos de control correctos, monedas de la lista ISO 4217,
 * importes con la escala de la moneda), no primitivos sin restriccion.
 */
public final class DomainGenerators {

    private DomainGenerators() {
    }

    /** Codigos ISO 4217 soportados, ordenados para que el generador sea determinista. */
    public static List<String> currencyCodes() {
        List<String> codes = new ArrayList<>(CurrencyCode.supportedCodes());
        Collections.sort(codes);
        return codes;
    }

    public static Arbitrary<CurrencyCode> currencies() {
        return Arbitraries.of(currencyCodes()).map(CurrencyCode::of);
    }

    /** IBAN valido (formato y modulo 97) sin espacios y en mayusculas. */
    public static Arbitrary<String> ibanStrings() {
        Arbitrary<String> country = Arbitraries.strings().withCharRange('A', 'Z').ofLength(2);
        Arbitrary<String> bban = Arbitraries.strings()
            .withCharRange('A', 'Z').withCharRange('0', '9').ofMinLength(11).ofMaxLength(30);
        return Combinators.combine(country, bban)
            .as((c, b) -> c + Iban.computeCheckDigits(c, b) + b);
    }

    public static Arbitrary<Iban> ibans() {
        return ibanStrings().map(Iban::of);
    }

    /** Importe (posiblemente negativo) con exactamente la escala de la moneda, hasta 15 digitos. */
    public static Arbitrary<MonetaryAmount> monetaryAmounts() {
        BigInteger limit = BigInteger.TEN.pow(15);
        return Combinators.combine(
                currencies(),
                Arbitraries.bigIntegers().between(limit.negate(), limit))
            .as((currency, unscaled) -> new MonetaryAmount(new BigDecimal(unscaled, currency.minorUnits()), currency));
    }

    /** Saldos validos de cuenta: no negativos con maximo 2 decimales. */
    public static Arbitrary<BigDecimal> balances() {
        return Arbitraries.bigIntegers().between(BigInteger.ZERO, BigInteger.TEN.pow(12))
            .map(unscaled -> new BigDecimal(unscaled, 2));
    }

    public static Arbitrary<String> emails() {
        Arbitrary<String> local = Arbitraries.strings().withCharRange('a', 'z').ofMinLength(1).ofMaxLength(20);
        Arbitrary<String> domain = Arbitraries.strings().withCharRange('a', 'z').ofMinLength(1).ofMaxLength(15);
        return Combinators.combine(local, domain).as((l, d) -> l + "@" + d + ".co");
    }

    public static Arbitrary<String> names() {
        return Arbitraries.strings().withCharRange('A', 'Z').withCharRange('a', 'z')
            .ofMinLength(1).ofMaxLength(30);
    }

    /** Datos validos para abrir una cuenta. */
    public static Arbitrary<AccountData> accountData() {
        return Combinators.combine(
                names(), emails(), Arbitraries.of("SAVINGS", "CHECKING", "PAYROLL"), balances())
            .as((name, email, type, balance) -> new AccountData(name, email, type, balance, null));
    }
}
