package co.com.pragma.accounts.infrastructure.iso20022;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.Map;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Propiedades (FIN-O-009 / PBT-02, PBT-03) para camt.053.001.13 y camt.053.001.08: para cualquier
 * estado de saldo valido, dominio -> XML -> dominio devuelve el mismo valor y el XML cumple el
 * XSD oficial de su version. jqwik hace shrinking y reporta la semilla ante un fallo.
 */
class Camt053RoundTripPropertiesTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-01T10:15:30Z"), ZoneOffset.UTC);

    /** El XSD oficial se carga una sola vez por version (parsearlo en cada intento seria lento). */
    private static final Map<Camt053Version, Iso20022XsdValidator> VALIDATORS = new EnumMap<>(Camt053Version.class);

    static {
        for (Camt053Version version : Camt053Version.values()) {
            VALIDATORS.put(version, new Iso20022XsdValidator(version));
        }
    }

    private static Iso20022BalanceStatementAdapter adapter(Camt053Version version, Iso20022XsdValidator validator) {
        return new Iso20022BalanceStatementAdapter(
            new Camt053Mapper(version), validator, CLOCK, Iso20022BalanceStatementAdapter::newIsoId);
    }

    @Provide
    Arbitrary<BalanceStatement> statements() {
        return Iso20022Generators.statements();
    }

    @Provide
    Arbitrary<Camt053Version> versions() {
        return Iso20022Generators.versions();
    }

    @Property(tries = 200)
    void everyValidStatementSurvivesTheXmlRoundTrip(
        @ForAll("versions") Camt053Version version, @ForAll("statements") BalanceStatement statement) {
        Iso20022BalanceStatementAdapter adapter = adapter(version, null);
        String xml = adapter.renderXml(statement);
        assertTrue(xml.contains(version.namespace()));
        assertEquals(statement, adapter.parseXml(xml));
    }

    @Property(tries = 200)
    void mappingWithoutXmlIsAlsoARoundTrip(
        @ForAll("versions") Camt053Version version, @ForAll("statements") BalanceStatement statement) {
        Camt053Mapper mapper = new Camt053Mapper(version);
        assertEquals(statement, mapper.fromMx(mapper.toMx(statement, "M", "S", OffsetDateTime.now())));
    }

    @Property(tries = 50)
    void everyGeneratedXmlCompliesWithTheOfficialXsdOfItsVersion(
        @ForAll("versions") Camt053Version version, @ForAll("statements") BalanceStatement statement) {
        Iso20022BalanceStatementAdapter adapter = adapter(version, null);
        Iso20022XsdValidator validator = VALIDATORS.get(version);
        String xml = adapter.renderXml(statement);
        assertDoesNotThrow(() -> validator.validate(xml));
    }
}
