package co.com.pragma.accounts.infrastructure.entrypoint.bian.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** BIAN schema {@code AccountIdentification} (subconjunto: Account, IBAN). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountIdentificationDto(
    @JsonProperty("Account") String account,
    @JsonProperty("IBAN") String iban
) {
}
