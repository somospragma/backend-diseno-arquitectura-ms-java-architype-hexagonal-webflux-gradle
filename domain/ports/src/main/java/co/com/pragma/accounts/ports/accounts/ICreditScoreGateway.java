package co.com.pragma.accounts.ports.accounts;

import co.com.pragma.accounts.model.accounts.CreditScore;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import reactor.core.publisher.Mono;

/**
 * Puerto de salida hacia un servicio externo de score crediticio.
 * El nombre es de dominio (CreditScore), nunca el del sistema externo. La
 * cuenta se referencia solo por su {@link AccountId}.
 */
public interface ICreditScoreGateway {
    Mono<CreditScore> fetchScore(AccountId accountId);
}
