package co.com.pragma.accounts.infrastructure.iso20022;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import com.prowidesoftware.swift.model.mx.AbstractMX;
import com.prowidesoftware.swift.model.mx.MxCamt05300108;
import com.prowidesoftware.swift.model.mx.MxCamt05300113;
import com.prowidesoftware.swift.model.mx.dic.AccountIdentification4Choice;
import com.prowidesoftware.swift.model.mx.dic.AccountStatement14;
import com.prowidesoftware.swift.model.mx.dic.AccountStatement9;
import com.prowidesoftware.swift.model.mx.dic.ActiveOrHistoricCurrencyAndAmount;
import com.prowidesoftware.swift.model.mx.dic.BalanceType10Choice;
import com.prowidesoftware.swift.model.mx.dic.BalanceType13;
import com.prowidesoftware.swift.model.mx.dic.BankToCustomerStatementV08;
import com.prowidesoftware.swift.model.mx.dic.BankToCustomerStatementV13;
import com.prowidesoftware.swift.model.mx.dic.CashAccount39;
import com.prowidesoftware.swift.model.mx.dic.CashAccount43;
import com.prowidesoftware.swift.model.mx.dic.CashBalance8;
import com.prowidesoftware.swift.model.mx.dic.CreditDebitCode;
import com.prowidesoftware.swift.model.mx.dic.DateAndDateTime2Choice;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Tests por ejemplos (PBT-10) del mapper en camt.053.001.13 (por defecto) y camt.053.001.08. */
class Camt053MapperTest {

    private static final Iban IBAN = Iban.of("GB82WEST12345698765432");
    private static final LocalDate DATE = LocalDate.of(2026, 3, 1);
    private static final OffsetDateTime CREATED = OffsetDateTime.of(2026, 3, 1, 10, 15, 30, 0, ZoneOffset.UTC);

    private BalanceStatement statement(String amount, String currency) {
        return new BalanceStatement(IBAN, MonetaryAmount.of(new BigDecimal(amount), currency), DATE);
    }

    // ---------------------------------------------------------------- comun a las dos versiones

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldExposeTheNamespaceOfItsVersion(Camt053Version version) {
        assertEquals(version.namespace(), new Camt053Mapper(version).namespace());
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldMapToTheMessageClassOfItsVersion(Camt053Version version) {
        AbstractMX mx = new Camt053Mapper(version).toMx(statement("1250.50", "USD"), "MSG1", "STMT1", CREATED);
        assertTrue(version == Camt053Version.V13 ? mx instanceof MxCamt05300113 : mx instanceof MxCamt05300108);
        assertTrue(mx.message().contains(version.namespace()), mx.message());
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldReadBackWhatItWrote(Camt053Version version) {
        Camt053Mapper mapper = new Camt053Mapper(version);
        BalanceStatement credit = statement("1250.50", "USD");
        BalanceStatement debit = statement("-0.01", "EUR");
        assertEquals(credit, mapper.fromMx(mapper.toMx(credit, "M", "S", CREATED)));
        assertEquals(debit, mapper.fromMx(mapper.toMx(debit, "M", "S", CREATED)));
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldEmitNegativeBalancesAsDebitWithAbsoluteAmount(Camt053Version version) {
        String xml = new Camt053Mapper(version).toMx(statement("-30", "JPY"), "MSG1", "STMT1", CREATED).message();
        assertTrue(plain(xml).contains("<CdtDbtInd>DBIT</CdtDbtInd>"), xml);
        assertTrue(plain(xml).contains(">30</Amt>") || plain(xml).contains(">30</"), xml);
    }

    @ParameterizedTest
    @EnumSource(Camt053Version.class)
    void shouldRejectADocumentOfTheOtherVersionAndNull(Camt053Version version) {
        Camt053Mapper mapper = new Camt053Mapper(version);
        Camt053Version other = version == Camt053Version.V13 ? Camt053Version.V08 : Camt053Version.V13;
        AbstractMX otherMx = new Camt053Mapper(other).toMx(statement("1.00", "USD"), "M", "S", CREATED);
        assertThrows(BusinessException.class, () -> mapper.fromMx(otherMx));
        assertThrows(BusinessException.class, () -> mapper.fromMx(null));
    }

    @Test
    void shouldFillTheMinimumFieldsOfV13() {
        MxCamt05300113 mx = (MxCamt05300113) new Camt053Mapper(Camt053Version.V13)
            .toMx(statement("1250.50", "USD"), "MSG1", "STMT1", CREATED);
        BankToCustomerStatementV13 document = mx.getBkToCstmrStmt();
        assertEquals("MSG1", document.getGrpHdr().getMsgId());
        assertEquals(CREATED, document.getGrpHdr().getCreDtTm());
        AccountStatement14 stmt = document.getStmt().get(0);
        assertEquals("STMT1", stmt.getId());
        assertEquals("GB82WEST12345698765432", stmt.getAcct().getId().getIBAN());
        assertClosingBalance(stmt.getBal().get(0));
    }

    @Test
    void shouldFillTheMinimumFieldsOfV08() {
        MxCamt05300108 mx = (MxCamt05300108) new Camt053Mapper(Camt053Version.V08)
            .toMx(statement("1250.50", "USD"), "MSG1", "STMT1", CREATED);
        BankToCustomerStatementV08 document = mx.getBkToCstmrStmt();
        assertEquals("MSG1", document.getGrpHdr().getMsgId());
        assertEquals(CREATED, document.getGrpHdr().getCreDtTm());
        AccountStatement9 stmt = document.getStmt().get(0);
        assertEquals("STMT1", stmt.getId());
        assertEquals("GB82WEST12345698765432", stmt.getAcct().getId().getIBAN());
        assertClosingBalance(stmt.getBal().get(0));
    }

    private static void assertClosingBalance(CashBalance8 balance) {
        assertEquals("CLBD", balance.getTp().getCdOrPrtry().getCd());
        assertEquals("USD", balance.getAmt().getCcy());
        assertEquals(new BigDecimal("1250.50"), balance.getAmt().getValue());
        assertEquals(CreditDebitCode.CRDT, balance.getCdtDbtInd());
        assertEquals(DATE, balance.getDt().getDt());
    }

    // ---------------------------------------------------------------- documentos incompletos v13

    @Test
    void v13ShouldRejectIncompleteDocuments() {
        Camt053Mapper mapper = new Camt053Mapper(Camt053Version.V13);
        assertThrows(BusinessException.class, () -> mapper.fromMx(new MxCamt05300113()));
        assertThrows(BusinessException.class,
            () -> mapper.fromMx(new MxCamt05300113().setBkToCstmrStmt(new BankToCustomerStatementV13())));
    }

    @Test
    void v13ShouldRejectStatementsWithoutRequiredElements() {
        Function<AccountStatement14, AbstractMX> doc = stmt ->
            new MxCamt05300113().setBkToCstmrStmt(new BankToCustomerStatementV13().addStmt(stmt));
        Camt053Mapper mapper = new Camt053Mapper(Camt053Version.V13);
        Function<AccountStatement14, AccountStatement14> withIban = stmt ->
            stmt.setAcct(new CashAccount43().setId(new AccountIdentification4Choice().setIBAN(IBAN.value())));
        assertMissing(mapper, doc.apply(new AccountStatement14())); // sin IBAN
        assertMissing(mapper, doc.apply(new AccountStatement14().setAcct(new CashAccount43()))); // sin id de cuenta
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()))); // sin saldos
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(new CashBalance8()))); // sin tipo
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(balanceWithCode("OPBD")))); // no CLBD
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(balanceWithCode("CLBD")))); // sin importe
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(
            balanceWithCode("CLBD").setAmt(new ActiveOrHistoricCurrencyAndAmount().setCcy("USD"))))); // sin valor
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(
            balanceWithCode("CLBD").setAmt(new ActiveOrHistoricCurrencyAndAmount().setValue(BigDecimal.ONE))))); // sin moneda
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(
            balanceWithCode("CLBD").setAmt(amount())))); // sin fecha
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement14()).addBal(
            balanceWithCode("CLBD").setAmt(amount()).setDt(new DateAndDateTime2Choice())))); // fecha sin Dt
    }

    @Test
    void v13ShouldRejectAnInvalidIbanOrAmountInTheDocument() {
        Camt053Mapper mapper = new Camt053Mapper(Camt053Version.V13);
        AccountStatement14 badIban = new AccountStatement14()
            .setAcct(new CashAccount43().setId(new AccountIdentification4Choice().setIBAN("GB00INVALID")))
            .addBal(completeBalance());
        AccountStatement14 badScale = new AccountStatement14()
            .setAcct(new CashAccount43().setId(new AccountIdentification4Choice().setIBAN(IBAN.value())))
            .addBal(completeBalance().setAmt(
                new ActiveOrHistoricCurrencyAndAmount().setCcy("USD").setValue(new BigDecimal("1.234"))));
        assertThrows(BusinessException.class, () -> mapper.fromMx(
            new MxCamt05300113().setBkToCstmrStmt(new BankToCustomerStatementV13().addStmt(badIban))));
        assertThrows(BusinessException.class, () -> mapper.fromMx(
            new MxCamt05300113().setBkToCstmrStmt(new BankToCustomerStatementV13().addStmt(badScale))));
    }

    // ---------------------------------------------------------------- documentos incompletos v08

    @Test
    void v08ShouldRejectIncompleteDocuments() {
        Camt053Mapper mapper = new Camt053Mapper(Camt053Version.V08);
        assertThrows(BusinessException.class, () -> mapper.fromMx(new MxCamt05300108()));
        assertThrows(BusinessException.class,
            () -> mapper.fromMx(new MxCamt05300108().setBkToCstmrStmt(new BankToCustomerStatementV08())));
    }

    @Test
    void v08ShouldRejectStatementsWithoutRequiredElements() {
        Function<AccountStatement9, AbstractMX> doc = stmt ->
            new MxCamt05300108().setBkToCstmrStmt(new BankToCustomerStatementV08().addStmt(stmt));
        Camt053Mapper mapper = new Camt053Mapper(Camt053Version.V08);
        Function<AccountStatement9, AccountStatement9> withIban = stmt ->
            stmt.setAcct(new CashAccount39().setId(new AccountIdentification4Choice().setIBAN(IBAN.value())));
        assertMissing(mapper, doc.apply(new AccountStatement9())); // sin IBAN
        assertMissing(mapper, doc.apply(new AccountStatement9().setAcct(new CashAccount39()))); // sin id de cuenta
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement9()))); // sin saldos
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement9()).addBal(new CashBalance8()))); // sin tipo
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement9()).addBal(
            new CashBalance8().setTp(new BalanceType13())))); // tipo sin codigo
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement9()).addBal(balanceWithCode("OPBD")))); // no CLBD
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement9()).addBal(balanceWithCode("CLBD")))); // sin importe
        assertMissing(mapper, doc.apply(withIban.apply(new AccountStatement9()).addBal(
            balanceWithCode("CLBD").setAmt(amount())))); // sin fecha
    }

    @Test
    void v08ShouldRejectAnInvalidIbanOrAmountInTheDocument() {
        Camt053Mapper mapper = new Camt053Mapper(Camt053Version.V08);
        AccountStatement9 badIban = new AccountStatement9()
            .setAcct(new CashAccount39().setId(new AccountIdentification4Choice().setIBAN("GB00INVALID")))
            .addBal(completeBalance());
        AccountStatement9 badScale = new AccountStatement9()
            .setAcct(new CashAccount39().setId(new AccountIdentification4Choice().setIBAN(IBAN.value())))
            .addBal(completeBalance().setAmt(
                new ActiveOrHistoricCurrencyAndAmount().setCcy("USD").setValue(new BigDecimal("1.234"))));
        assertThrows(BusinessException.class, () -> mapper.fromMx(
            new MxCamt05300108().setBkToCstmrStmt(new BankToCustomerStatementV08().addStmt(badIban))));
        assertThrows(BusinessException.class, () -> mapper.fromMx(
            new MxCamt05300108().setBkToCstmrStmt(new BankToCustomerStatementV08().addStmt(badScale))));
    }

    // ---------------------------------------------------------------- utilidades

    private static void assertMissing(Camt053Mapper mapper, AbstractMX mx) {
        assertThrows(BusinessException.class, () -> mapper.fromMx(mx));
    }

    private static CashBalance8 balanceWithCode(String code) {
        return new CashBalance8().setTp(new BalanceType13().setCdOrPrtry(new BalanceType10Choice().setCd(code)));
    }

    private static ActiveOrHistoricCurrencyAndAmount amount() {
        return new ActiveOrHistoricCurrencyAndAmount().setCcy("USD").setValue(BigDecimal.ONE);
    }

    private static CashBalance8 completeBalance() {
        return balanceWithCode("CLBD").setAmt(amount()).setDt(new DateAndDateTime2Choice().setDt(DATE));
    }

    /** Quita el prefijo de namespace que agrega Prowide (p. ej. {@code <camt:MsgId>}) para comparar por texto. */
    private static String plain(String xml) {
        return xml.replaceAll("(</?)[A-Za-z][A-Za-z0-9]*:", "$1");
    }
}
