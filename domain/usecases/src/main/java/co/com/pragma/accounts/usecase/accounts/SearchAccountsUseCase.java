package co.com.pragma.accounts.usecase.accounts;

import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.AccountSearchCriteria;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;

/**
 * Busqueda de cuentas por criterios (HTTP QUERY: busqueda segura e idempotente
 * con body). Aplica un tope de resultados para nunca devolver colecciones
 * ilimitadas (API-O-005).
 */
@RequiredArgsConstructor
public class SearchAccountsUseCase {

    private final IAccountRepository accountRepository;

    public Flux<Account> execute(AccountSearchCriteria criteria, int limit) {
        return accountRepository.search(criteria, limit);
    }
}
