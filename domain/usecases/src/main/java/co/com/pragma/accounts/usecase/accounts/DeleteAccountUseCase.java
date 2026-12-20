package co.com.pragma.accounts.usecase.accounts;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/**
 * Elimina una cuenta: el agregado registra AccountDeleted, se borra del
 * repositorio y, solo tras el borrado exitoso, se publican los eventos.
 */
@RequiredArgsConstructor
public class DeleteAccountUseCase {

    private final IAccountRepository accountRepository;
    private final IDomainEventPublisher eventPublisher;
    private final Clock clock;

    public Mono<Void> execute(String id) {
        return Mono.defer(() -> accountRepository.findById(AccountId.of(id)))
            .switchIfEmpty(Mono.error(new AccountNotFoundException(id)))
            .flatMap(account -> {
                account.delete(clock.instant());
                return accountRepository.deleteById(account.getId())
                    .then(Mono.defer(() -> eventPublisher.publishAll(account.pullEvents())));
            });
    }
}
