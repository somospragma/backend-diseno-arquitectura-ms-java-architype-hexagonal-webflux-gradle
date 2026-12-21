package co.com.pragma.accounts.infrastructure.iso20022;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.math.BigDecimal;
import java.net.URL;
import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Validacion XSD (FIN-O-010) del XML generado contra el XSD OFICIAL de iso20022.org de cada
 * version (v13 y v08), tomado del classpath (copiado de contracts/iso20022 en el build). Solo se
 * omite si el recurso faltara en el classpath.
 */
class Camt053OfficialXsdTest {

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void generatedDocumentsMustComplyWithTheOfficialXsd(Camt053Version version) {
        URL xsd = Iso20022XsdValidator.bundledResource(version);
        assumeTrue(xsd != null, "XSD oficial no presente: ver docs/profiles.md");
        Iso20022XsdValidator validator = new Iso20022XsdValidator(version, xsd);
        assertTrue(validator.isAvailable());
        Iso20022BalanceStatementAdapter adapter = new Iso20022BalanceStatementAdapter(
            new Camt053Mapper(version), validator, Clock.systemUTC(), Iso20022BalanceStatementAdapter::newIsoId);
        BalanceStatement statement = new BalanceStatement(
            Iban.of("GB82WEST12345698765432"),
            MonetaryAmount.of(new BigDecimal("-1250.50"), "USD"),
            LocalDate.of(2026, 3, 1));
        // renderXml valida contra el XSD y lanza si el documento no cumple.
        String xml = adapter.renderXml(statement);
        assertTrue(xml.contains(version.namespace()));
    }
}
