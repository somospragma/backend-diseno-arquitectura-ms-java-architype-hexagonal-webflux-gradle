package co.com.pragma.accounts.usecase.accounts;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.CreditScore;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.ICreditScoreGateway;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/**
 * Consulta el score de una cuenta existente combinando el repositorio de
 * cuentas (verifica que exista) con el gateway externo de score (resiliente).
 */
@RequiredArgsConstructor
public class GetCreditScoreUseCase {

    private final IAccountRepository accountRepository;
    private final ICreditScoreGateway creditScoreGateway;

    public Mono<CreditScore> execute(String accountId) {
        return Mono.defer(() -> accountRepository.findById(AccountId.of(accountId)))
            .switchIfEmpty(Mono.error(new AccountNotFoundException(accountId)))
            .flatMap(account -> creditScoreGateway.fetchScore(account.getId()));
    }
}
