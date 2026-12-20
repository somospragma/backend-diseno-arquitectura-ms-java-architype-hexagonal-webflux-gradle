package co.com.pragma.accounts.model.accounts.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.shared.DomainEvent;
import co.com.pragma.accounts.model.testsupport.DomainGenerators;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Propiedades del agregado Account (invariantes y round-trip restore(snapshot(open(x)))). */
class AccountPropertiesTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:15:30Z");

    @Provide
    Arbitrary<AccountData> accountData() {
        return DomainGenerators.accountData();
    }

    @Provide
    Arbitrary<BigDecimal> balances() {
        return DomainGenerators.balances();
    }

    @Provide
    Arbitrary<String> emails() {
        return DomainGenerators.emails();
    }

    @Property
    void openedAccountAlwaysRegistersExactlyOneOpenedEventAndIsActive(@ForAll("accountData") AccountData data) {
        Account account = Account.open(data, NOW);

        List<DomainEvent> events = account.pullEvents();

        assertEquals(AccountStatus.ACTIVE, account.getStatus());
        assertEquals(1, events.size());
        assertEquals("ACCOUNT_CREATED", events.get(0).type());
        assertEquals(account.getId().value(), events.get(0).aggregateId());
    }

    @Property
    void restoreOfASnapshotOfAnOpenedAccountPreservesEverythingWithoutEvents(@ForAll("accountData") AccountData data) {
        Account opened = Account.open(data, NOW);

        Account restored = Account.restore(
            opened.getId().value(),
            opened.getHolderName(),
            opened.getEmail().value(),
            opened.getAccountType(),
            opened.getBalance().amount(),
            opened.getStatus().name(),
            opened.getCreatedAt());

        assertEquals(opened, restored);
        assertEquals(opened.getHolderName(), restored.getHolderName());
        assertEquals(opened.getEmail(), restored.getEmail());
        assertEquals(opened.getAccountType(), restored.getAccountType());
        assertEquals(opened.getBalance(), restored.getBalance());
        assertEquals(opened.getStatus(), restored.getStatus());
        assertEquals(opened.getCreatedAt(), restored.getCreatedAt());
        assertTrue(restored.pullEvents().isEmpty());
    }

    @Property
    void patchingTheBalanceNeverTouchesTheOtherFields(
        @ForAll("accountData") AccountData data, @ForAll("balances") BigDecimal newBalance) {
        Account account = Account.open(data, NOW);

        account.apply(new AccountData(null, null, null, newBalance, null), NOW);

        assertEquals(Money.of(newBalance), account.getBalance());
        assertEquals(data.holderName(), account.getHolderName());
        assertEquals(data.accountType(), account.getAccountType());
        assertEquals(EmailAddress.of(data.email()), account.getEmail());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
    }

    @Property
    void replacingTwiceWithTheSameDataIsIdempotentOnState(@ForAll("accountData") AccountData data) {
        Account account = Account.open(data, NOW);
        AccountData replacement = new AccountData("Name", "x@pragma.co", "CHECKING", BigDecimal.ONE, null);

        account.replace(replacement, NOW);
        String firstHolder = account.getHolderName();
        Money firstBalance = account.getBalance();
        account.replace(replacement, NOW);

        assertEquals(firstHolder, account.getHolderName());
        assertEquals(firstBalance, account.getBalance());
        assertEquals(AccountStatus.ACTIVE, account.getStatus());
    }

    @Property
    void moneyAndEmailAcceptEveryGeneratedValidValue(
        @ForAll("balances") BigDecimal balance, @ForAll("emails") String email) {
        assertEquals(Money.of(balance), Money.of(balance.setScale(4)));
        assertEquals(email, EmailAddress.of(email).value());
    }
}
