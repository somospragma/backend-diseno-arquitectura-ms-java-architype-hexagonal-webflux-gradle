package co.com.pragma.accounts.model.accounts.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.account.event.AccountDeleted;
import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.accounts.account.event.AccountUpdated;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.exception.ErrorCatalog;
import co.com.pragma.accounts.model.shared.DomainEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests de ejemplo (PBT-10) del agregado raiz Account. */
class AccountTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:15:30Z");
    private static final Instant LATER = Instant.parse("2026-03-02T00:00:00Z");

    private AccountData data() {
        return new AccountData("Ada Lovelace", "ada@pragma.co", "SAVINGS", new BigDecimal("10.50"), "FROZEN");
    }

    private Account opened() {
        Account account = Account.open(data(), NOW);
        account.pullEvents();
        return account;
    }

    // --- open ---

    @Test
    void openCreatesActiveAccountWithGeneratedIdAndUtcCreationTime() {
        Account account = Account.open(data(), NOW);

        assertNotNull(account.getId());
        assertFalse(account.getId().value().isBlank());
        assertEquals("Ada Lovelace", account.getHolderName());
        assertEquals(EmailAddress.of("ada@pragma.co"), account.getEmail());
        assertEquals("SAVINGS", account.getAccountType());
        assertEquals(Money.of(new BigDecimal("10.5")), account.getBalance());
        // El estado de apertura siempre es ACTIVE, aunque el dato traiga otro.
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 15, 30), account.getCreatedAt());
        assertFalse(account.isDeleted());
    }

    @Test
    void openRegistersExactlyOneAccountOpenedEventWithStableType() {
        Account account = Account.open(data(), NOW);

        List<DomainEvent> events = account.pullEvents();

        assertEquals(1, events.size());
        DomainEvent event = events.get(0);
        assertTrue(event instanceof AccountOpened);
        assertEquals("ACCOUNT_CREATED", event.type());
        assertEquals(account.getId().value(), event.aggregateId());
        assertEquals(NOW, event.occurredAt());
        assertEquals(1, event.schemaVersion());
        assertFalse(event.eventId().isBlank());
    }

    @Test
    void openGeneratesDifferentIdsAndAllowsMissingEmail() {
        AccountData noEmail = new AccountData("Ada", null, "SAVINGS", BigDecimal.ZERO, null);

        Account first = Account.open(noEmail, NOW);
        Account second = Account.open(noEmail, NOW);

        assertNull(first.getEmail());
        assertNotEquals(first.getId(), second.getId());
        assertNotEquals(first, second);
    }

    @Test
    void openRejectsInvalidData() {
        assertValidationError(() -> Account.open(new AccountData(" ", "a@b.co", "SAVINGS", BigDecimal.ONE, null), NOW));
        assertValidationError(() -> Account.open(new AccountData(null, "a@b.co", "SAVINGS", BigDecimal.ONE, null), NOW));
        assertValidationError(() -> Account.open(new AccountData("Ada", "a@b.co", "", BigDecimal.ONE, null), NOW));
        assertValidationError(() -> Account.open(new AccountData("Ada", "a@b.co", "SAVINGS", null, null), NOW));
        assertValidationError(() -> Account.open(new AccountData("Ada", "a@b.co", "SAVINGS", BigDecimal.valueOf(-1), null), NOW));
        assertValidationError(() -> Account.open(new AccountData("Ada", "not-an-email", "SAVINGS", BigDecimal.ONE, null), NOW));
    }

    // --- restore ---

    @Test
    void restoreRehydratesWithoutRegisteringEvents() {
        LocalDateTime created = LocalDateTime.of(2025, 1, 2, 3, 4);

        Account account = Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, "ACTIVE", created);

        assertEquals("acc-1", account.getId().value());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertEquals(created, account.getCreatedAt());
        assertTrue(account.pullEvents().isEmpty());
    }

    @Test
    void restoreToleratesMissingOptionalFields() {
        Account account = Account.restore("acc-1", null, null, null, null, null, null);

        assertNull(account.getEmail());
        assertNull(account.getBalance());
        assertNull(account.getStatus());
        assertNull(account.getCreatedAt());
        assertNull(account.getHolderName());
        assertNull(account.getAccountType());
    }

    @Test
    void restoreTreatsBlankEmailAndStatusAsMissingAndRejectsBlankId() {
        Account account = Account.restore("acc-1", "Ada", "  ", "SAVINGS", null, " ", null);

        assertNull(account.getEmail());
        assertNull(account.getStatus());
        assertValidationError(() -> Account.restore(" ", null, null, null, null, null, null));
        assertValidationError(() -> Account.restore("acc-1", null, null, null, null, "WEIRD", null));
    }

    // --- replace ---

    @Test
    void replaceChangesDataKeepsIdAndCreationAndRegistersAccountUpdated() {
        Account account = Account.restore("acc-1", "Old", "old@pragma.co", "SAVINGS", BigDecimal.ONE, "FROZEN",
            LocalDateTime.of(2025, 1, 1, 0, 0));

        account.replace(new AccountData("New", "new@pragma.co", "CHECKING", BigDecimal.TEN, null), LATER);

        assertEquals("acc-1", account.getId().value());
        assertEquals(LocalDateTime.of(2025, 1, 1, 0, 0), account.getCreatedAt());
        assertEquals("New", account.getHolderName());
        assertEquals(EmailAddress.of("new@pragma.co"), account.getEmail());
        assertEquals("CHECKING", account.getAccountType());
        assertEquals(Money.of(BigDecimal.TEN), account.getBalance());
        // sin estado en el reemplazo, se conserva el actual
        assertEquals(AccountStatus.FROZEN, account.getStatus());
        List<DomainEvent> events = account.pullEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0) instanceof AccountUpdated);
        assertEquals("ACCOUNT_UPDATED", events.get(0).type());
        assertEquals(LATER, events.get(0).occurredAt());
        assertEquals("acc-1", events.get(0).aggregateId());
    }

    @Test
    void replaceCanChangeStatusAndClearEmail() {
        Account account = opened();

        account.replace(new AccountData("Ada", null, "SAVINGS", BigDecimal.ONE, "closed"), LATER);

        assertEquals(AccountStatus.CLOSED, account.getStatus());
        assertNull(account.getEmail());
    }

    @Test
    void replaceRejectsInvalidDataWithoutRegisteringEvents() {
        Account account = opened();

        assertValidationError(() -> account.replace(new AccountData("", null, "SAVINGS", BigDecimal.ONE, null), LATER));
        assertValidationError(() -> account.replace(new AccountData("Ada", null, " ", BigDecimal.ONE, null), LATER));
        assertValidationError(() -> account.replace(new AccountData("Ada", null, "SAVINGS", null, null), LATER));
        assertValidationError(() -> account.replace(new AccountData("Ada", "bad", "SAVINGS", BigDecimal.ONE, null), LATER));
        assertValidationError(() -> account.replace(new AccountData("Ada", null, "SAVINGS", BigDecimal.ONE, "NOPE"), LATER));
        assertTrue(account.pullEvents().isEmpty());
    }

    // --- apply (patch) ---

    @Test
    void applyChangesOnlyPresentFields() {
        Account account = opened();

        account.apply(new AccountData(null, null, null, null, "FROZEN"), LATER);

        assertEquals(AccountStatus.FROZEN, account.getStatus());
        assertEquals("Ada Lovelace", account.getHolderName());
        assertEquals("SAVINGS", account.getAccountType());
        assertEquals(Money.of(new BigDecimal("10.50")), account.getBalance());
        assertEquals(EmailAddress.of("ada@pragma.co"), account.getEmail());
    }

    @Test
    void applyChangesEveryFieldWhenAllArePresentAndIgnoresBlankText() {
        Account account = opened();

        account.apply(new AccountData("Grace", "grace@pragma.co", "CHECKING", BigDecimal.valueOf(5), "INACTIVE"), LATER);

        assertEquals("Grace", account.getHolderName());
        assertEquals(EmailAddress.of("grace@pragma.co"), account.getEmail());
        assertEquals("CHECKING", account.getAccountType());
        assertEquals(Money.of(BigDecimal.valueOf(5)), account.getBalance());
        assertEquals(AccountStatus.INACTIVE, account.getStatus());

        account.apply(new AccountData(" ", " ", " ", null, " "), LATER);

        assertEquals("Grace", account.getHolderName());
        assertEquals(AccountStatus.INACTIVE, account.getStatus());
    }

    @Test
    void applyRegistersAccountUpdatedAndValidatesPresentFields() {
        Account account = opened();

        account.apply(new AccountData(null, null, null, null, null), LATER);

        List<DomainEvent> events = account.pullEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0) instanceof AccountUpdated);
        assertValidationError(() -> account.apply(new AccountData(null, "bad", null, null, null), LATER));
        assertValidationError(() -> account.apply(new AccountData(null, null, null, BigDecimal.valueOf(-5), null), LATER));
        assertValidationError(() -> account.apply(new AccountData(null, null, null, null, "NOPE"), LATER));
    }

    // --- delete ---

    @Test
    void deleteRegistersAccountDeletedAndBlocksFurtherOperations() {
        Account account = opened();

        account.delete(LATER);

        assertTrue(account.isDeleted());
        List<DomainEvent> events = account.pullEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0) instanceof AccountDeleted);
        assertEquals("ACCOUNT_DELETED", events.get(0).type());
        assertInvalidState(() -> account.delete(LATER));
        assertInvalidState(() -> account.replace(data(), LATER));
        assertInvalidState(() -> account.apply(data(), LATER));
        assertTrue(account.pullEvents().isEmpty());
    }

    // --- eventos y identidad ---

    @Test
    void pullEventsReturnsPendingEventsOnceInOrder() {
        Account account = Account.open(data(), NOW);
        account.apply(new AccountData(null, null, null, null, "FROZEN"), LATER);

        List<DomainEvent> events = account.pullEvents();

        assertEquals(2, events.size());
        assertTrue(events.get(0) instanceof AccountOpened);
        assertTrue(events.get(1) instanceof AccountUpdated);
        assertNotEquals(events.get(0).eventId(), events.get(1).eventId());
        assertTrue(account.pullEvents().isEmpty());
    }

    @Test
    void accountsAreEqualByIdentity() {
        Account a = Account.restore("acc-1", "A", null, null, null, null, null);
        Account sameId = Account.restore("acc-1", "B", null, null, null, null, null);
        Account other = Account.restore("acc-2", "A", null, null, null, null, null);

        assertEquals(a, sameId);
        assertEquals(a.hashCode(), sameId.hashCode());
        assertNotEquals(a, other);
    }

    private static void assertValidationError(org.junit.jupiter.api.function.Executable executable) {
        BusinessException error = assertThrows(BusinessException.class, executable);
        assertEquals(ErrorCatalog.VALIDATION_ERROR.code(), error.code());
    }

    private static void assertInvalidState(org.junit.jupiter.api.function.Executable executable) {
        BusinessException error = assertThrows(BusinessException.class, executable);
        assertEquals(ErrorCatalog.ACCOUNT_INVALID_STATE.code(), error.code());
    }
}
