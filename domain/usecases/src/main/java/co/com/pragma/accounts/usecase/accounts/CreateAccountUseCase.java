package co.com.pragma.accounts.usecase.accounts;

import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Mono;

/**
 * Abre una cuenta: el agregado valida y registra AccountOpened; el caso de uso
 * lo persiste y, solo si el guardado tuvo exito, publica los eventos.
 */
@RequiredArgsConstructor
public class CreateAccountUseCase {

    private final IAccountRepository accountRepository;
    private final IDomainEventPublisher eventPublisher;
    private final Clock clock;

    public Mono<Account> execute(AccountData data) {
        return Mono.fromSupplier(() -> Account.open(data, clock.instant()))
            .flatMap(account -> accountRepository.save(account)
                .flatMap(saved -> eventPublisher.publishAll(account.pullEvents()).thenReturn(saved)));
    }
}
