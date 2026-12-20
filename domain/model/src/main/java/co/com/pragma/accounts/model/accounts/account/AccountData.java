package co.com.pragma.accounts.model.accounts.account;

import java.math.BigDecimal;

/**
 * Datos de entrada del agregado Account (comando de apertura, reemplazo o
 * parche). Son valores crudos: el agregado los valida y los convierte en
 * value objects. En un parche, un campo nulo o en blanco significa "sin cambio".
 */
public record AccountData(
    String holderName,
    String email,
    String accountType,
    BigDecimal balance,
    String status
) {
}
