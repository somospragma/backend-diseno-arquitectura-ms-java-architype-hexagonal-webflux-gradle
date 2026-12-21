package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountIdentificationDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountStatusDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountTypeDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.BalanceDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.CurrentAccountFacilityDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.ItemInventoryDto;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountStatus;
import co.com.pragma.accounts.model.shared.CurrencyCode;
import co.com.pragma.accounts.model.shared.DomainValidation;
import java.math.BigDecimal;

/**
 * Traduccion BIAN DTO <-> comandos/vistas de dominio. Mapa de campos:
 * <ul>
 *   <li>CustomerReference.ItemInventoryType &lt;-&gt; holderName</li>
 *   <li>AccountType.Currentaccounttypevalues &lt;-&gt; accountType</li>
 *   <li>AccountBalance.AssetHolding &lt;-&gt; balance (decimal en texto)</li>
 *   <li>AccountStatus.Accountstatustypevalues &lt;-&gt; status (Enabled=ACTIVE, Disabled=INACTIVE/FROZEN,
 *       Deleted=CLOSED, Pending/Proforma=INACTIVE)</li>
 *   <li>CurrentAccountNumber.Account &lt;-&gt; id de la cuenta (solo respuesta)</li>
 *   <li>AccountCurrency: se valida (ISO 4217) pero el dominio actual no lo persiste</li>
 * </ul>
 */
public final class BianCurrentAccountMapper {

    static final String BALANCE_TYPE = "ClosingBooked";
    static final String CREDIT = "Credit";

    private BianCurrentAccountMapper() {
    }

    /** Initiate / Update: datos de la cuenta. Los campos ausentes quedan nulos ("sin cambio" en Update). */
    public static AccountData toAccountData(CurrentAccountFacilityDto dto) {
        requireBody(dto);
        if (dto.accountCurrency() != null) {
            CurrencyCode.of(dto.accountCurrency());
        }
        return new AccountData(
            dto.customerReference() == null ? null : dto.customerReference().itemInventoryType(),
            null,
            dto.accountType() == null ? null : dto.accountType().currentaccounttypevalues(),
            toBalance(dto.accountBalance()),
            toDomainStatus(dto.accountStatus()));
    }

    /** Control: solo el estado, que es obligatorio. */
    public static AccountData toControlData(CurrentAccountFacilityDto dto) {
        requireBody(dto);
        String status = toDomainStatus(dto.accountStatus());
        if (status == null) {
            throw DomainValidation.invalid("AccountStatus", "AccountStatus is required to control an account");
        }
        return new AccountData(null, null, null, null, status);
    }

    /** Vista BIAN de la cuenta (respuesta de las 4 operaciones). */
    public static CurrentAccountFacilityDto toDto(Account account) {
        return new CurrentAccountFacilityDto(
            new AccountIdentificationDto(account.getId().value(), null),
            account.getHolderName() == null ? null : new ItemInventoryDto(account.getHolderName()),
            account.getAccountType() == null ? null : new AccountTypeDto(account.getAccountType()),
            null,
            account.getBalance() == null ? null
                : new BalanceDto(BALANCE_TYPE, CREDIT, account.getBalance().amount().toPlainString()),
            account.getStatus() == null ? null : new AccountStatusDto(toBianStatus(account.getStatus())));
    }

    static String toBianStatus(AccountStatus status) {
        return switch (status) {
            case ACTIVE -> "Enabled";
            case INACTIVE, FROZEN -> "Disabled";
            case CLOSED -> "Deleted";
        };
    }

    static String toDomainStatus(AccountStatusDto dto) {
        if (dto == null || dto.accountstatustypevalues() == null) {
            return null;
        }
        return switch (dto.accountstatustypevalues()) {
            case "Enabled" -> AccountStatus.ACTIVE.name();
            case "Disabled", "Pending", "Proforma" -> AccountStatus.INACTIVE.name();
            case "Deleted" -> AccountStatus.CLOSED.name();
            default -> throw DomainValidation.invalid("AccountStatus",
                "Unknown BIAN account status: " + dto.accountstatustypevalues());
        };
    }

    private static BigDecimal toBalance(BalanceDto dto) {
        if (dto == null || dto.assetHolding() == null) {
            return null;
        }
        try {
            return new BigDecimal(dto.assetHolding());
        } catch (NumberFormatException e) {
            throw DomainValidation.invalid("AccountBalance", "AccountBalance.AssetHolding is not a decimal number");
        }
    }

    private static void requireBody(CurrentAccountFacilityDto dto) {
        if (dto == null) {
            throw DomainValidation.invalid("body", "Request body is required");
        }
    }
}
