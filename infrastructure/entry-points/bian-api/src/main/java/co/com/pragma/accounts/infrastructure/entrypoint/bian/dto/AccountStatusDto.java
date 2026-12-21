package co.com.pragma.accounts.infrastructure.entrypoint.bian.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** BIAN schema {@code Accountstatustypevalues} (Enabled, Disabled, Deleted, Proforma, Pending). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountStatusDto(
    @JsonProperty("Accountstatustypevalues") String accountstatustypevalues
) {
}
