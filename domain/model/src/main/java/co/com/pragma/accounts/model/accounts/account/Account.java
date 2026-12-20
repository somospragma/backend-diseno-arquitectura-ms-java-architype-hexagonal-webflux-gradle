package co.com.pragma.accounts.model.accounts.account;

import co.com.pragma.accounts.model.accounts.account.event.AccountDeleted;
import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.accounts.account.event.AccountUpdated;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.exception.ErrorCatalog;
import co.com.pragma.accounts.model.sensitive.Sensitive;
import co.com.pragma.accounts.model.shared.AggregateRoot;
import co.com.pragma.accounts.model.shared.DomainValidation;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * Raiz del agregado Account (bounded context Accounts). Constructor privado:
 * se crea con {@link #open} (registra {@link AccountOpened}) o se rehidrata con
 * {@link #restore} (no registra eventos). Los metodos de negocio validan las
 * invariantes y registran el evento correspondiente; no hay setters publicos.
 * Es sincrono y puro: el flujo reactivo vive en los casos de uso.
 */
public final class Account extends AggregateRoot<AccountId> {

    private String holderName;
    /** Dato sensible (PII): se enmascara en logs y respuestas. */
    @Sensitive(value = Sensitive.Classification.PII, strategy = Sensitive.Strategy.EMAIL)
    private EmailAddress email;
    private String accountType;
    private Money balance;
    private AccountStatus status;
    private final LocalDateTime createdAt;
    private boolean deleted;

    private Account(AccountId id, String holderName, EmailAddress email, String accountType,
                    Money balance, AccountStatus status, LocalDateTime createdAt) {
        super(id);
        this.holderName = holderName;
        this.email = email;
        this.accountType = accountType;
        this.balance = balance;
        this.status = status;
        this.createdAt = createdAt;
    }

    /** Abre una cuenta nueva: queda ACTIVE y registra {@link AccountOpened}. */
    public static Account open(AccountData data, Instant now) {
        Account account = new Account(
            AccountId.generate(),
            DomainValidation.requireText(data.holderName(), "holderName"),
            optionalEmail(data.email()),
            DomainValidation.requireText(data.accountType(), "accountType"),
            Money.of(data.balance()),
            AccountStatus.ACTIVE,
            LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        account.registerEvent(AccountOpened.of(account.getId().value(), now));
        return account;
    }

    /** Rehidrata una cuenta persistida. No valida reglas de apertura ni registra eventos. */
    public static Account restore(String id, String holderName, String email, String accountType,
                                  BigDecimal balance, String status, LocalDateTime createdAt) {
        return new Account(
            AccountId.of(id),
            holderName,
            optionalEmail(email),
            accountType,
            balance == null ? null : Money.of(balance),
            isBlank(status) ? null : AccountStatus.parse(status),
            createdAt);
    }

    /** Reemplazo total (PUT). Conserva id y fecha de creacion; el estado solo cambia si se informa. */
    public void replace(AccountData data, Instant now) {
        ensureNotDeleted();
        // Se valida todo antes de mutar: un error no deja el agregado a medias.
        String newHolderName = DomainValidation.requireText(data.holderName(), "holderName");
        EmailAddress newEmail = optionalEmail(data.email());
        String newAccountType = DomainValidation.requireText(data.accountType(), "accountType");
        Money newBalance = Money.of(data.balance());
        AccountStatus newStatus = isBlank(data.status()) ? this.status : AccountStatus.parse(data.status());
        this.holderName = newHolderName;
        this.email = newEmail;
        this.accountType = newAccountType;
        this.balance = newBalance;
        this.status = newStatus;
        registerEvent(AccountUpdated.of(getId().value(), now));
    }

    /** Actualizacion parcial (PATCH): solo aplica los campos presentes. */
    public void apply(AccountData patch, Instant now) {
        ensureNotDeleted();
        // Se valida todo antes de mutar: un error no deja el agregado a medias.
        String newHolderName = isBlank(patch.holderName()) ? this.holderName : patch.holderName();
        EmailAddress newEmail = isBlank(patch.email()) ? this.email : EmailAddress.of(patch.email());
        String newAccountType = isBlank(patch.accountType()) ? this.accountType : patch.accountType();
        AccountStatus newStatus = isBlank(patch.status()) ? this.status : AccountStatus.parse(patch.status());
        Money newBalance = patch.balance() == null ? this.balance : Money.of(patch.balance());
        this.holderName = newHolderName;
        this.email = newEmail;
        this.accountType = newAccountType;
        this.status = newStatus;
        this.balance = newBalance;
        registerEvent(AccountUpdated.of(getId().value(), now));
    }

    /** Marca la cuenta como eliminada y registra {@link AccountDeleted}. */
    public void delete(Instant now) {
        ensureNotDeleted();
        this.deleted = true;
        registerEvent(AccountDeleted.of(getId().value(), now));
    }

    public String getHolderName() {
        return holderName;
    }

    public EmailAddress getEmail() {
        return email;
    }

    public String getAccountType() {
        return accountType;
    }

    public Money getBalance() {
        return balance;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public boolean isDeleted() {
        return deleted;
    }

    private void ensureNotDeleted() {
        if (deleted) {
            throw new BusinessException(
                ErrorCatalog.ACCOUNT_INVALID_STATE.code(),
                "Account " + getId().value() + " is deleted",
                Map.of("accountId", getId().value()));
        }
    }

    private static EmailAddress optionalEmail(String email) {
        return isBlank(email) ? null : EmailAddress.of(email);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
