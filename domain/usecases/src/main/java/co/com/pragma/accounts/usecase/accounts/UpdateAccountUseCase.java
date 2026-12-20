package co.com.pragma.accounts.usecase.accounts;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/**
 * Reemplazo total de una cuenta existente (HTTP PUT). Idempotente: aplicar la
 * misma peticion N veces deja el mismo estado. Falla con 404 si no existe.
 * La regla de reemplazo vive en el agregado ({@code Account.replace}).
 */
@RequiredArgsConstructor
public class UpdateAccountUseCase {

    private final IAccountRepository accountRepository;
    private final IDomainEventPublisher eventPublisher;
    private final Clock clock;

    public Mono<Account> execute(String id, AccountData replacement) {
        return Mono.defer(() -> accountRepository.findById(AccountId.of(id)))
            .switchIfEmpty(Mono.error(new AccountNotFoundException(id)))
            .flatMap(account -> {
                account.replace(replacement, clock.instant());
                return accountRepository.save(account)
                    .flatMap(saved -> eventPublisher.publishAll(account.pullEvents()).thenReturn(saved));
            });
    }
}
