package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountStatusDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountTypeDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.BalanceDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.CurrentAccountFacilityDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.ItemInventoryDto;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountStatus;
import co.com.pragma.accounts.model.exception.BusinessException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class BianCurrentAccountMapperTest {

    private CurrentAccountFacilityDto dto(String status, String assetHolding, String currency) {
        return new CurrentAccountFacilityDto(
            null,
            new ItemInventoryDto("Ada Lovelace"),
            new AccountTypeDto("PersonalCurrentAccount"),
            currency,
            assetHolding == null ? null : new BalanceDto(null, null, assetHolding),
            status == null ? null : new AccountStatusDto(status));
    }

    @Test
    void shouldMapBianDtoToAccountData() {
        AccountData data = BianCurrentAccountMapper.toAccountData(dto("Enabled", "125.50", "COP"));

        assertEquals("Ada Lovelace", data.holderName());
        assertNull(data.email());
        assertEquals("PersonalCurrentAccount", data.accountType());
        assertEquals(new BigDecimal("125.50"), data.balance());
        assertEquals("ACTIVE", data.status());
    }

    @Test
    void shouldLeaveMissingBianFieldsAsNull() {
        AccountData data = BianCurrentAccountMapper.toAccountData(
            new CurrentAccountFacilityDto(null, null, null, null, null, null));

        assertEquals(new AccountData(null, null, null, null, null), data);
    }

    @Test
    void shouldRejectInvalidBianInputWithValidationErrors() {
        assertThrows(BusinessException.class, () -> BianCurrentAccountMapper.toAccountData(null));
        assertThrows(BusinessException.class,
            () -> BianCurrentAccountMapper.toAccountData(dto("Enabled", "not-a-number", null)));
        assertThrows(BusinessException.class,
            () -> BianCurrentAccountMapper.toAccountData(dto("Enabled", "1", "ZZZ")));
        assertThrows(BusinessException.class,
            () -> BianCurrentAccountMapper.toAccountData(dto("Unknown", "1", null)));
    }

    @Test
    void shouldMapEveryBianStatusToADomainStatus() {
        assertEquals("ACTIVE", BianCurrentAccountMapper.toDomainStatus(new AccountStatusDto("Enabled")));
        assertEquals("INACTIVE", BianCurrentAccountMapper.toDomainStatus(new AccountStatusDto("Disabled")));
        assertEquals("INACTIVE", BianCurrentAccountMapper.toDomainStatus(new AccountStatusDto("Pending")));
        assertEquals("INACTIVE", BianCurrentAccountMapper.toDomainStatus(new AccountStatusDto("Proforma")));
        assertEquals("CLOSED", BianCurrentAccountMapper.toDomainStatus(new AccountStatusDto("Deleted")));
        assertNull(BianCurrentAccountMapper.toDomainStatus(null));
        assertNull(BianCurrentAccountMapper.toDomainStatus(new AccountStatusDto(null)));
    }

    @Test
    void shouldMapEveryDomainStatusToABianStatus() {
        assertEquals("Enabled", BianCurrentAccountMapper.toBianStatus(AccountStatus.ACTIVE));
        assertEquals("Disabled", BianCurrentAccountMapper.toBianStatus(AccountStatus.INACTIVE));
        assertEquals("Disabled", BianCurrentAccountMapper.toBianStatus(AccountStatus.FROZEN));
        assertEquals("Deleted", BianCurrentAccountMapper.toBianStatus(AccountStatus.CLOSED));
    }

    @Test
    void controlRequiresOnlyTheStatus() {
        AccountData data = BianCurrentAccountMapper.toControlData(dto("Disabled", "99", "USD"));

        assertEquals(new AccountData(null, null, null, null, "INACTIVE"), data);
        assertThrows(BusinessException.class, () -> BianCurrentAccountMapper.toControlData(dto(null, null, null)));
        assertThrows(BusinessException.class, () -> BianCurrentAccountMapper.toControlData(null));
    }

    @Test
    void shouldMapAccountToBianView() {
        Account account = Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", new BigDecimal("10.50"), "FROZEN", null);

        CurrentAccountFacilityDto view = BianCurrentAccountMapper.toDto(account);

        assertEquals("acc-1", view.currentAccountNumber().account());
        assertEquals("Ada", view.customerReference().itemInventoryType());
        assertEquals("SAVINGS", view.accountType().currentaccounttypevalues());
        assertEquals("10.50", view.accountBalance().assetHolding());
        assertEquals("ClosingBooked", view.accountBalance().type());
        assertEquals("Credit", view.accountBalance().creditDebitIndicator());
        assertEquals("Disabled", view.accountStatus().accountstatustypevalues());
        assertNull(view.accountCurrency());
    }

    @Test
    void shouldOmitMissingAccountFieldsInTheBianView() {
        CurrentAccountFacilityDto view = BianCurrentAccountMapper.toDto(
            Account.restore("acc-1", null, null, null, null, null, null));

        assertEquals("acc-1", view.currentAccountNumber().account());
        assertNull(view.customerReference());
        assertNull(view.accountType());
        assertNull(view.accountBalance());
        assertNull(view.accountStatus());
    }
}
