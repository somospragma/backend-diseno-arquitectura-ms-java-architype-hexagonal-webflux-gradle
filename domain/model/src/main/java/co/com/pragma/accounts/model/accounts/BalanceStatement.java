package co.com.pragma.accounts.model.accounts;

import co.com.pragma.accounts.model.shared.DomainValidation;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import co.com.pragma.accounts.model.shared.ValueObject;
import java.time.LocalDate;

/**
 * Estado de saldo de una cuenta en una fecha (cierre del dia). Value object del
 * perfil ISO 20022: el adaptador lo proyecta a un camt.053.001.08. Un importe
 * negativo es un saldo deudor.
 */
public record BalanceStatement(Iban account, MonetaryAmount balance, LocalDate date) implements ValueObject {

    public BalanceStatement {
        if (account == null) {
            throw DomainValidation.invalid("account", "account must not be null");
        }
        if (balance == null) {
            throw DomainValidation.invalid("balance", "balance must not be null");
        }
        if (date == null) {
            throw DomainValidation.invalid("date", "date must not be null");
        }
    }
}
