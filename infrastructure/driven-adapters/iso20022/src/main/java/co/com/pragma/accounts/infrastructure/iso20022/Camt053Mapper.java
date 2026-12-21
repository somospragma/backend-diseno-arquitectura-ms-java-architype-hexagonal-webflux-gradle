package co.com.pragma.accounts.infrastructure.iso20022;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.shared.DomainValidation;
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
import com.prowidesoftware.swift.model.mx.dic.GroupHeader116;
import com.prowidesoftware.swift.model.mx.dic.GroupHeader81;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Mapper dominio &lt;-&gt; camt.053 (BankToCustomerStatement) sobre el modelo Prowide, un solo
 * codigo parametrizado por {@link Camt053Version} (v13 por defecto, v08). Subconjunto minimo,
 * identico en ambas versiones: GrpHdr/MsgId, GrpHdr/CreDtTm, Stmt/Id, Stmt/Acct/Id/IBAN,
 * Stmt/Bal (Tp/CdOrPrtry/Cd = CLBD, Amt@Ccy, CdtDbtInd, Dt/Dt). El Bal (CashBalance8) es el
 * mismo tipo en las dos versiones; cambian el namespace y los envolventes (GroupHeader,
 * AccountStatement, CashAccount). Un saldo negativo se emite como importe absoluto con
 * CdtDbtInd = DBIT y se reconstruye con signo al leer.
 */
public class Camt053Mapper {

    /** Codigo ISO de saldo de cierre (closing booked). */
    static final String CLOSING_BOOKED = "CLBD";

    private final Camt053Version version;

    public Camt053Mapper(Camt053Version version) {
        this.version = Objects.requireNonNull(version, "version");
    }

    public Camt053Version version() {
        return version;
    }

    /** Namespace del documento que emite y acepta este mapper. */
    public String namespace() {
        return version.namespace();
    }

    public AbstractMX toMx(
        BalanceStatement statement, String messageId, String statementId, OffsetDateTime createdAt) {
        MonetaryAmount balance = statement.balance();
        CashBalance8 closingBalance = new CashBalance8()
            .setTp(new BalanceType13().setCdOrPrtry(new BalanceType10Choice().setCd(CLOSING_BOOKED)))
            .setAmt(new ActiveOrHistoricCurrencyAndAmount()
                .setCcy(balance.currency().value())
                .setValue(balance.abs().amount()))
            .setCdtDbtInd(balance.isNegative() ? CreditDebitCode.DBIT : CreditDebitCode.CRDT)
            .setDt(new DateAndDateTime2Choice().setDt(statement.date()));
        AccountIdentification4Choice accountId = new AccountIdentification4Choice().setIBAN(statement.account().value());
        return switch (version) {
            case V13 -> {
                GroupHeader116 header = new GroupHeader116();
                header.setMsgId(messageId);
                header.setCreDtTm(createdAt);
                AccountStatement14 stmt = new AccountStatement14()
                    .setId(statementId)
                    .setAcct(new CashAccount43().setId(accountId))
                    .addBal(closingBalance);
                BankToCustomerStatementV13 document = new BankToCustomerStatementV13()
                    .setGrpHdr(header)
                    .addStmt(stmt);
                yield new MxCamt05300113().setBkToCstmrStmt(document);
            }
            case V08 -> {
                GroupHeader81 header = new GroupHeader81();
                header.setMsgId(messageId);
                header.setCreDtTm(createdAt);
                AccountStatement9 stmt = new AccountStatement9()
                    .setId(statementId)
                    .setAcct(new CashAccount39().setId(accountId))
                    .addBal(closingBalance);
                BankToCustomerStatementV08 document = new BankToCustomerStatementV08()
                    .setGrpHdr(header)
                    .addStmt(stmt);
                yield new MxCamt05300108().setBkToCstmrStmt(document);
            }
        };
    }

    /** Parsea el XML con el modelo de la version configurada; null si Prowide no puede leerlo. */
    public AbstractMX parse(String xml) {
        try {
            return switch (version) {
                case V13 -> MxCamt05300113.parse(xml);
                case V08 -> MxCamt05300108.parse(xml);
            };
        } catch (RuntimeException e) {
            // Prowide devuelve null ante XML invalido, pero algunos fallos de parseo lanzan.
            return null;
        }
    }

    public BalanceStatement fromMx(AbstractMX mx) {
        if (mx == null) {
            throw DomainValidation.invalid("camt.053", "BkToCstmrStmt is required");
        }
        if (version == Camt053Version.V13 && mx instanceof MxCamt05300113 v13) {
            BankToCustomerStatementV13 document = require(v13.getBkToCstmrStmt(), "BkToCstmrStmt");
            if (document.getStmt().isEmpty()) {
                throw DomainValidation.invalid("camt.053", "Stmt is required");
            }
            AccountStatement14 stmt = document.getStmt().get(0);
            return toDomain(stmt.getAcct() == null ? null : stmt.getAcct().getId(), stmt.getBal());
        }
        if (version == Camt053Version.V08 && mx instanceof MxCamt05300108 v08) {
            BankToCustomerStatementV08 document = require(v08.getBkToCstmrStmt(), "BkToCstmrStmt");
            if (document.getStmt().isEmpty()) {
                throw DomainValidation.invalid("camt.053", "Stmt is required");
            }
            AccountStatement9 stmt = document.getStmt().get(0);
            return toDomain(stmt.getAcct() == null ? null : stmt.getAcct().getId(), stmt.getBal());
        }
        throw DomainValidation.invalid("camt.053", "Document is not a " + version.messageId() + " message");
    }

    /** Parte comun a ambas versiones: Stmt/Acct/Id/IBAN y Stmt/Bal CLBD. */
    private static BalanceStatement toDomain(AccountIdentification4Choice accountId, List<CashBalance8> balances) {
        String iban = require(accountId == null ? null : accountId.getIBAN(), "Stmt/Acct/Id/IBAN");
        CashBalance8 closing = balances.stream()
            .filter(Camt053Mapper::isClosingBooked)
            .findFirst()
            .orElseThrow(() -> DomainValidation.invalid("camt.053", "Stmt/Bal with code CLBD is required"));
        ActiveOrHistoricCurrencyAndAmount amount = require(closing.getAmt(), "Stmt/Bal/Amt");
        MonetaryAmount balance = MonetaryAmount.of(
            require(amount.getValue(), "Stmt/Bal/Amt"), require(amount.getCcy(), "Stmt/Bal/Amt@Ccy"));
        if (closing.getCdtDbtInd() == CreditDebitCode.DBIT) {
            balance = balance.negate();
        }
        return new BalanceStatement(
            Iban.of(iban),
            balance,
            require(closing.getDt() == null ? null : closing.getDt().getDt(), "Stmt/Bal/Dt/Dt"));
    }

    private static boolean isClosingBooked(CashBalance8 balance) {
        return balance.getTp() != null
            && balance.getTp().getCdOrPrtry() != null
            && CLOSING_BOOKED.equals(balance.getTp().getCdOrPrtry().getCd());
    }

    private static <T> T require(T value, String element) {
        if (value == null) {
            throw DomainValidation.invalid("camt.053", element + " is required");
        }
        return value;
    }
}
