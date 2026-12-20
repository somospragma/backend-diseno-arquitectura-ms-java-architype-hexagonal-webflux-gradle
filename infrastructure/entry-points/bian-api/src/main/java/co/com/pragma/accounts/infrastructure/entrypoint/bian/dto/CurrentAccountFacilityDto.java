package co.com.pragma.accounts.infrastructure.entrypoint.bian.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Subconjunto minimo de los schemas oficiales BIAN v14 {@code InitiateCurrentAccountFacility},
 * {@code UpdateCurrentAccountFacility}, {@code ControlCurrentAccountFacility} y
 * {@code RetrieveCurrentAccountFacility} (los cuatro comparten estas propiedades).
 * Nombres de campo EXACTOS del YAML oficial.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CurrentAccountFacilityDto(
    @JsonProperty("CurrentAccountNumber") AccountIdentificationDto currentAccountNumber,
    @JsonProperty("CustomerReference") ItemInventoryDto customerReference,
    @JsonProperty("AccountType") AccountTypeDto accountType,
    @JsonProperty("AccountCurrency") String accountCurrency,
    @JsonProperty("AccountBalance") BalanceDto accountBalance,
    @JsonProperty("AccountStatus") AccountStatusDto accountStatus
) {
}
