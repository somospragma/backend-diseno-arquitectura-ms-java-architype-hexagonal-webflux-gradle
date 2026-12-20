package co.com.pragma.accounts.infrastructure.entrypoint.bian.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** BIAN schema {@code ItemInventory} (referencia al titular de la cuenta). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ItemInventoryDto(
    @JsonProperty("ItemInventoryType") String itemInventoryType
) {
}
