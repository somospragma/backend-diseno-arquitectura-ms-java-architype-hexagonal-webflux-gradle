package co.com.pragma.accounts.model.accounts.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.accounts.account.event.AccountDeleted;
import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.accounts.account.event.AccountUpdated;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AccountValueObjectsTest {

    // --- AccountId ---

    @Test
    void accountIdRejectsBlankAndGeneratesUniqueIds() {
        assertThrows(BusinessException.class, () -> AccountId.of(null));
        assertThrows(BusinessException.class, () -> AccountId.of(""));
        assertThrows(BusinessException.class, () -> AccountId.of("   "));
        assertEquals("acc-1", AccountId.of("acc-1").value());
        assertEquals(AccountId.of("acc-1"), AccountId.of("acc-1"));
        assertNotEquals(AccountId.generate(), AccountId.generate());
        assertEquals(36, AccountId.generate().value().length());
    }

    // --- EmailAddress ---

    @Test
    void emailAddressValidatesFormatAndLength() {
        assertEquals("ada@pragma.co", EmailAddress.of("ada@pragma.co").value());
        assertEquals("a@localhost", EmailAddress.of("a@localhost").value());
        assertThrows(BusinessException.class, () -> EmailAddress.of(null));
        assertThrows(BusinessException.class, () -> EmailAddress.of(" "));
        assertThrows(BusinessException.class, () -> EmailAddress.of("plain"));
        assertThrows(BusinessException.class, () -> EmailAddress.of("@pragma.co"));
        assertThrows(BusinessException.class, () -> EmailAddress.of("a@"));
        assertThrows(BusinessException.class, () -> EmailAddress.of("a b@pragma.co"));
        assertThrows(BusinessException.class, () -> EmailAddress.of("a@b@c"));
    }

    @Test
    void emailAddressEnforcesMaxLengthOf254() {
        String domain = "@pragma.co";
        String atLimit = "a".repeat(EmailAddress.MAX_LENGTH - domain.length()) + domain;
        String overLimit = "a".repeat(EmailAddress.MAX_LENGTH - domain.length() + 1) + domain;

        assertEquals(EmailAddress.MAX_LENGTH, EmailAddress.of(atLimit).value().length());
        assertThrows(BusinessException.class, () -> EmailAddress.of(overLimit));
    }

    @Test
    void emailAddressToStringDoesNotLeakThePii() {
        assertFalse(EmailAddress.of("ada@pragma.co").toString().contains("ada"));
    }

    // --- Money ---

    @Test
    void moneyAcceptsNonNegativeAmountsWithUpToTwoDecimals() {
        assertEquals(BigDecimal.ZERO, Money.of(BigDecimal.ZERO).amount());
        assertEquals(new BigDecimal("10.55"), Money.of(new BigDecimal("10.55")).amount());
        assertEquals(new BigDecimal("10.500"), Money.of(new BigDecimal("10.500")).amount());
    }

    @Test
    void moneyRejectsNullNegativeAndTooManyDecimals() {
        assertThrows(BusinessException.class, () -> Money.of(null));
        assertThrows(BusinessException.class, () -> Money.of(new BigDecimal("-0.01")));
        assertThrows(BusinessException.class, () -> Money.of(new BigDecimal("1.001")));
    }

    @Test
    void moneyEqualityIsNumeric() {
        Money ten = Money.of(BigDecimal.TEN);
        Money tenWithDecimals = Money.of(new BigDecimal("10.00"));

        assertEquals(ten, tenWithDecimals);
        assertEquals(ten.hashCode(), tenWithDecimals.hashCode());
        assertNotEquals(ten, Money.of(BigDecimal.ONE));
        assertNotEquals(ten, null);
        assertNotEquals(ten, BigDecimal.TEN);
    }

    // --- AccountStatus ---

    @Test
    void accountStatusParsesIgnoringCaseAndSpaces() {
        assertEquals(AccountStatus.ACTIVE, AccountStatus.parse("ACTIVE"));
        assertEquals(AccountStatus.FROZEN, AccountStatus.parse(" frozen "));
        assertEquals(AccountStatus.CLOSED, AccountStatus.parse("Closed"));
        assertEquals(AccountStatus.INACTIVE, AccountStatus.parse("inactive"));
    }

    @Test
    void accountStatusRejectsBlankAndUnknown() {
        assertThrows(BusinessException.class, () -> AccountStatus.parse(null));
        assertThrows(BusinessException.class, () -> AccountStatus.parse(" "));
        assertThrows(BusinessException.class, () -> AccountStatus.parse("ENABLED"));
    }

    // --- eventos de dominio ---

    @Test
    void domainEventsExposeStableTypesAndSchemaVersion() {
        Instant now = Instant.parse("2026-03-01T00:00:00Z");

        AccountOpened opened = AccountOpened.of("acc-1", now);
        AccountUpdated updated = AccountUpdated.of("acc-1", now);
        AccountDeleted deleted = AccountDeleted.of("acc-1", now);

        assertEquals("ACCOUNT_CREATED", opened.type());
        assertEquals("ACCOUNT_UPDATED", updated.type());
        assertEquals("ACCOUNT_DELETED", deleted.type());
        assertEquals(1, opened.schemaVersion());
        assertEquals(1, updated.schemaVersion());
        assertEquals(1, deleted.schemaVersion());
        assertEquals("acc-1", opened.aggregateId());
        assertEquals(now, updated.occurredAt());
        assertNotEquals(opened.eventId(), AccountOpened.of("acc-1", now).eventId());
        assertNotEquals(updated.eventId(), AccountUpdated.of("acc-1", now).eventId());
        assertNotEquals(deleted.eventId(), AccountDeleted.of("acc-1", now).eventId());
    }

    // --- BalanceStatement (perfil ISO 20022) ---

    @Test
    void balanceStatementRequiresAllFields() {
        Iban iban = Iban.of("GB82WEST12345698765432");
        MonetaryAmount amount = MonetaryAmount.of(BigDecimal.TEN, "USD");
        LocalDate date = LocalDate.of(2026, 3, 1);

        BalanceStatement statement = new BalanceStatement(iban, amount, date);

        assertEquals(iban, statement.account());
        assertEquals(amount, statement.balance());
        assertEquals(date, statement.date());
        assertThrows(BusinessException.class, () -> new BalanceStatement(null, amount, date));
        assertThrows(BusinessException.class, () -> new BalanceStatement(iban, null, date));
        assertThrows(BusinessException.class, () -> new BalanceStatement(iban, amount, null));
    }

    // --- atomicidad del agregado ---

    @Test
    void failedPatchDoesNotMutateTheAggregate() {
        Account account = Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, "ACTIVE", null);

        assertThrows(BusinessException.class, () ->
            account.apply(new AccountData("Changed", null, null, null, "NOPE"), Instant.EPOCH));

        assertEquals("Ada", account.getHolderName());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertTrue(account.pullEvents().isEmpty());
    }

    @Test
    void failedReplaceDoesNotMutateTheAggregate() {
        Account account = Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, "ACTIVE", null);

        assertThrows(BusinessException.class, () ->
            account.replace(new AccountData("Changed", null, "CHECKING", BigDecimal.valueOf(-1), null), Instant.EPOCH));

        assertEquals("Ada", account.getHolderName());
        assertEquals("SAVINGS", account.getAccountType());
        assertTrue(account.pullEvents().isEmpty());
    }
}
