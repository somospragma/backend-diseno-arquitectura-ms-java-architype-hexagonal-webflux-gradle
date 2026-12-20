package co.com.pragma.accounts.usecase.accounts;

import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class GetAccountUseCaseTest {

    @Mock
    private IAccountRepository accountRepository;

    @Test
    void shouldReturnAccountWhenExists() {
        Account account = Account.restore("acc-1", null, null, null, null, "ACTIVE", null);
        when(accountRepository.findById(AccountId.of("acc-1"))).thenReturn(Mono.just(account));
        GetAccountUseCase useCase = new GetAccountUseCase(accountRepository);

        StepVerifier.create(useCase.execute("acc-1"))
            .expectNextMatches(result -> result.getId().value().equals("acc-1"))
            .verifyComplete();
    }

    @Test
    void shouldErrorWhenAccountDoesNotExist() {
        when(accountRepository.findById(AccountId.of("acc-404"))).thenReturn(Mono.empty());
        GetAccountUseCase useCase = new GetAccountUseCase(accountRepository);

        StepVerifier.create(useCase.execute("acc-404"))
            .expectError(AccountNotFoundException.class)
            .verify();
    }

    @Test
    void shouldErrorWithValidationWhenIdIsBlank() {
        StepVerifier.create(new GetAccountUseCase(accountRepository).execute(" "))
            .expectError(BusinessException.class)
            .verify();
    }

    @Test
    void shouldListAllWithLimit() {
        when(accountRepository.findAll(10)).thenReturn(Flux.just(
            Account.restore("a", null, null, null, null, null, null),
            Account.restore("b", null, null, null, null, null, null)));

        StepVerifier.create(new GetAccountUseCase(accountRepository).findAll(10))
            .expectNextCount(2)
            .verifyComplete();
    }
}
