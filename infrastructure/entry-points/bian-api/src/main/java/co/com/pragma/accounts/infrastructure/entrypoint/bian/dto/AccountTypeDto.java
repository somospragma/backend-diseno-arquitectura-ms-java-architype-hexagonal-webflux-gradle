package co.com.pragma.accounts.infrastructure.entrypoint.bian.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** BIAN schema {@code Currentaccounttypevalues}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountTypeDto(
    @JsonProperty("Currentaccounttypevalues") String currentaccounttypevalues
) {
}
