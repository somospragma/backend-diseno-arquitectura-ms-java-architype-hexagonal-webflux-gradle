package co.com.pragma.accounts.infrastructure.iso20022;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Valida el validador con un XSD sintetico y con los XSD oficiales empaquetados de cada version. */
class Iso20022XsdValidatorTest {

    private static final String XSD = """
        <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" elementFormDefault="qualified">
          <xs:element name="Doc">
            <xs:complexType>
              <xs:sequence>
                <xs:element name="Value" type="xs:integer"/>
              </xs:sequence>
            </xs:complexType>
          </xs:element>
        </xs:schema>
        """;

    @TempDir
    Path tempDir;

    private Iso20022XsdValidator validator() throws IOException {
        Path xsd = tempDir.resolve("doc.xsd");
        Files.writeString(xsd, XSD);
        return new Iso20022XsdValidator(Camt053Version.V13, xsd.toUri().toURL());
    }

    private static String validXml(Camt053Version version) {
        return new Iso20022BalanceStatementAdapter(
            new Camt053Mapper(version), null, Clock.systemUTC(), Iso20022BalanceStatementAdapter::newIsoId)
            .renderXml(new BalanceStatement(
                Iban.of("GB82WEST12345698765432"),
                MonetaryAmount.of(new BigDecimal("10.50"), "GBP"),
                LocalDate.of(2026, 1, 31)));
    }

    @Test
    void shouldAcceptDocumentsThatMatchTheSchema() throws IOException {
        Iso20022XsdValidator validator = validator();
        assertTrue(validator.isAvailable());
        assertDoesNotThrow(() -> validator.validate("<Doc><Value>1</Value></Doc>"));
    }

    @Test
    void shouldRejectDocumentsThatDoNotMatchTheSchema() throws IOException {
        Iso20022XsdValidator validator = validator();
        assertThrows(BusinessException.class, () -> validator.validate("<Doc><Value>abc</Value></Doc>"));
        assertThrows(BusinessException.class, () -> validator.validate("<Other/>"));
        assertThrows(BusinessException.class, () -> validator.validate("not xml"));
    }

    @Test
    void shouldRejectAnInvalidXsdFile() throws IOException {
        Path broken = tempDir.resolve("broken.xsd");
        Files.writeString(broken, "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\"><xs:oops/></xs:schema>");
        assertThrows(IllegalStateException.class,
            () -> new Iso20022XsdValidator(Camt053Version.V13, broken.toUri().toURL()));
    }

    @Test
    void shouldBeUnavailableWithoutAnXsd() {
        Iso20022XsdValidator missing = new Iso20022XsdValidator(Camt053Version.V13, null);
        assertFalse(missing.isAvailable());
        assertEquals("XSD oficial no presente: ver docs/profiles.md",
            assertThrows(IllegalStateException.class, () -> missing.validate("<a/>")).getMessage());
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldLoadTheBundledOfficialXsdOfEachVersion(Camt053Version version) {
        Iso20022XsdValidator validator = new Iso20022XsdValidator(version);
        assertTrue(validator.isAvailable());
        assertEquals(version, validator.version());
        assertDoesNotThrow(() -> validator.validate(validXml(version)));
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldRejectADocumentWithoutMsgId(Camt053Version version) {
        String xml = validXml(version).replaceAll("<(\\w+:)?MsgId>[^<]*</(\\w+:)?MsgId>", "");
        assertFalse(xml.contains("MsgId"));
        assertThrows(BusinessException.class, () -> new Iso20022XsdValidator(version).validate(xml));
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldRejectADocumentWithTheNamespaceOfAnotherVersion(Camt053Version version) {
        Camt053Version other = version == Camt053Version.V13 ? Camt053Version.V08 : Camt053Version.V13;
        String xml = validXml(other);
        assertThrows(BusinessException.class, () -> new Iso20022XsdValidator(version).validate(xml));
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldRejectAnInvalidCurrency(Camt053Version version) {
        String valid = validXml(version);
        String xml = valid.replace("Ccy=\"GBP\"", "Ccy=\"gb1\"");
        assertNotEquals(valid, xml);
        assertThrows(BusinessException.class, () -> new Iso20022XsdValidator(version).validate(xml));
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldRejectADocumentWithoutBalance(Camt053Version version) {
        String xml = validXml(version).replaceAll("(?s)<(\\w+:)?Bal>.*</(\\w+:)?Bal>", "");
        assertFalse(xml.contains("Bal>"));
        assertThrows(BusinessException.class, () -> new Iso20022XsdValidator(version).validate(xml));
    }
}
