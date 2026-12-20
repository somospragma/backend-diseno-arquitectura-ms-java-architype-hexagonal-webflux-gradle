package co.com.pragma.accounts.usecase.accounts;

import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountSearchCriteria;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class SearchAccountsUseCaseTest {

    @Mock
    private IAccountRepository accountRepository;

    @InjectMocks
    private SearchAccountsUseCase useCase;

    @Test
    void shouldDelegateSearchToRepositoryWithLimit() {
        AccountSearchCriteria criteria = new AccountSearchCriteria("ACTIVE", null, null);
        when(accountRepository.search(criteria, 50))
            .thenReturn(Flux.just(Account.restore("acc-1", null, null, null, null, "ACTIVE", null)));

        StepVerifier.create(useCase.execute(criteria, 50))
            .expectNextCount(1)
            .verifyComplete();
    }
}
