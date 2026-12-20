package co.com.pragma.accounts.infrastructure.entrypoint.bian.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * BIAN schema {@code Balance} (subconjunto). El schema oficial no define un campo de
 * importe: el saldo viaja en {@code AssetHolding} como decimal en texto.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BalanceDto(
    @JsonProperty("Type") String type,
    @JsonProperty("CreditDebitIndicator") String creditDebitIndicator,
    @JsonProperty("AssetHolding") String assetHolding
) {
}
