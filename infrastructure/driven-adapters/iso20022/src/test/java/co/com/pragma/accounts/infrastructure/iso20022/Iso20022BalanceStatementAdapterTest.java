package co.com.pragma.accounts.infrastructure.iso20022;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import reactor.blockhound.BlockHound;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

class Iso20022BalanceStatementAdapterTest {

    private static final BalanceStatement STATEMENT = new BalanceStatement(
        Iban.of("GB82WEST12345698765432"),
        MonetaryAmount.of(new BigDecimal("1250.50"), "USD"),
        LocalDate.of(2026, 3, 1));

    @BeforeAll
    static void installBlockHound() {
        // BlockHound activo: el adaptador no debe bloquear hilos non-blocking (parallel/single).
        BlockHound.install();
    }

    private Iso20022BalanceStatementAdapter adapter(Camt053Version version) {
        AtomicInteger sequence = new AtomicInteger();
        return new Iso20022BalanceStatementAdapter(
            new Camt053Mapper(version),
            new Iso20022XsdValidator(version),
            Clock.fixed(Instant.parse("2026-03-01T10:15:30Z"), ZoneOffset.UTC),
            () -> "ID" + sequence.incrementAndGet());
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void emitShouldProduceACamt053DocumentWithTheMinimumFields(Camt053Version version) {
        StepVerifier.create(adapter(version).emit(STATEMENT))
            .assertNext(xml -> {
                assertTrue(xml.contains(version.namespace()), xml);
                assertTrue(plain(xml).contains("<MsgId>ID1</MsgId>"), xml);
                assertTrue(plain(xml).contains("<IBAN>GB82WEST12345698765432</IBAN>"), xml);
                assertTrue(plain(xml).contains("<Cd>CLBD</Cd>"), xml);
                assertTrue(xml.contains("Ccy=\"USD\""), xml);
                assertTrue(plain(xml).contains("<CdtDbtInd>CRDT</CdtDbtInd>"), xml);
                assertTrue(xml.contains("2026-03-01"), xml);
                assertTrue(xml.contains("2026-03-01T10:15:30"), xml);
            })
            .verifyComplete();
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void emitShouldNotBlockNonBlockingThreads(Camt053Version version) {
        // El trabajo de JAXB y XSD corre en boundedElastic aunque se suscriba desde un hilo parallel.
        StepVerifier.create(adapter(version).emit(STATEMENT).subscribeOn(Schedulers.parallel()))
            .expectNextCount(1)
            .verifyComplete();
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void readShouldRebuildTheDomainStatementFromTheXml(Camt053Version version) {
        Iso20022BalanceStatementAdapter adapter = adapter(version);
        StepVerifier.create(adapter.emit(STATEMENT).flatMap(adapter::read))
            .expectNext(STATEMENT)
            .verifyComplete();
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void readShouldRejectBlankMalformedAndDtdDocuments(Camt053Version version) {
        Iso20022BalanceStatementAdapter adapter = adapter(version);
        StepVerifier.create(adapter.read(" ")).expectError(BusinessException.class).verify();
        StepVerifier.create(adapter.read(null)).expectError(BusinessException.class).verify();
        StepVerifier.create(adapter.read("<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>"))
            .expectError(BusinessException.class).verify();
        StepVerifier.create(adapter.read("<!ENTITY e \"x\">")).expectError(BusinessException.class).verify();
        StepVerifier.create(adapter.read("this is not xml")).expectError(BusinessException.class).verify();
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void readShouldRejectADocumentOfAnotherVersion(Camt053Version version) {
        Camt053Version other = version == Camt053Version.V13 ? Camt053Version.V08 : Camt053Version.V13;
        StepVerifier.create(adapter(other).emit(STATEMENT).flatMap(adapter(version)::read))
            .expectError(BusinessException.class)
            .verify();
    }

    @Test
    void shouldNotValidateWhenTheXsdIsMissingAndSaySo() {
        Iso20022XsdValidator missing = new Iso20022XsdValidator(Camt053Version.V13, null);
        assertFalse(missing.isAvailable());
        assertEquals("XSD oficial no presente: ver docs/profiles.md",
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> missing.validate("<a/>"))
                .getMessage());
    }

    @Test
    void emitShouldFailWithAValidatorErrorWhenTheGeneratedXmlDoesNotMatchTheXsd() throws Exception {
        Path xsd = Files.createTempFile("strict", ".xsd");
        try {
            Files.writeString(xsd, """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" elementFormDefault="qualified"
                           targetNamespace="urn:other" xmlns="urn:other">
                  <xs:element name="Other" type="xs:string"/>
                </xs:schema>
                """);
            Iso20022BalanceStatementAdapter strict = new Iso20022BalanceStatementAdapter(
                new Camt053Mapper(Camt053Version.V13),
                new Iso20022XsdValidator(Camt053Version.V13, xsd.toUri().toURL()),
                Clock.systemUTC(),
                Iso20022BalanceStatementAdapter::newIsoId);
            StepVerifier.create(strict.emit(STATEMENT))
                .expectError(BusinessException.class)
                .verify();
        } finally {
            Files.deleteIfExists(xsd);
        }
    }

    @Test
    void newIsoIdShouldBeAMax35TextWithoutHyphens() {
        String id = Iso20022BalanceStatementAdapter.newIsoId();
        assertEquals(32, id.length());
        assertFalse(id.contains("-"));
    }

    /** Quita el prefijo de namespace que agrega Prowide (p. ej. {@code <camt:MsgId>}) para comparar por texto. */
    private static String plain(String xml) {
        return xml.replaceAll("(</?)[A-Za-z][A-Za-z0-9]*:", "$1");
    }
}
