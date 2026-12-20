package co.com.pragma.accounts.ports.accounts;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import reactor.core.publisher.Mono;

/**
 * Puerto de salida del perfil ISO 20022: emite el estado de saldo de una cuenta
 * como mensaje estandar (camt.053.001.08). Devuelve el documento XML emitido.
 * El dominio no conoce el formato: lo implementa el adaptador anticorrupcion.
 */
public interface IBalanceStatementGateway {
    Mono<String> emit(BalanceStatement statement);
}
