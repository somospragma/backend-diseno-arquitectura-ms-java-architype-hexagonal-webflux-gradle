package co.com.pragma.accounts.usecase.accounts;

import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.CreditScore;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.ICreditScoreGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class GetCreditScoreUseCaseTest {

    @Mock
    private IAccountRepository accountRepository;

    @Mock
    private ICreditScoreGateway creditScoreGateway;

    @Test
    void shouldReturnScoreWhenAccountExists() {
        when(accountRepository.findById(AccountId.of("acc-1")))
            .thenReturn(Mono.just(Account.restore("acc-1", null, null, null, null, null, null)));
        when(creditScoreGateway.fetchScore(AccountId.of("acc-1")))
            .thenReturn(Mono.just(new CreditScore("acc-1", 700, "A")));

        StepVerifier.create(new GetCreditScoreUseCase(accountRepository, creditScoreGateway).execute("acc-1"))
            .expectNextMatches(s -> s.score() == 700)
            .verifyComplete();
    }

    @Test
    void shouldErrorWhenAccountDoesNotExist() {
        when(accountRepository.findById(AccountId.of("missing"))).thenReturn(Mono.empty());

        StepVerifier.create(new GetCreditScoreUseCase(accountRepository, creditScoreGateway).execute("missing"))
            .expectError(AccountNotFoundException.class)
            .verify();
    }
}
