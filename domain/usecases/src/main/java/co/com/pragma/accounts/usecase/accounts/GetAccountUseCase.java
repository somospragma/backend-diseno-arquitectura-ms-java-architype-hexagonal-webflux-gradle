package co.com.pragma.accounts.usecase.accounts;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import lombok.RequiredArgsConstructor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RequiredArgsConstructor
public class GetAccountUseCase {

    private final IAccountRepository accountRepository;

    public Mono<Account> execute(String id) {
        return Mono.defer(() -> accountRepository.findById(AccountId.of(id)))
            .switchIfEmpty(Mono.error(new AccountNotFoundException(id)));
    }

    public Flux<Account> findAll(int limit) {
        return accountRepository.findAll(limit);
    }
}
