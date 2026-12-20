package co.com.pragma.accounts.usecase.accounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.model.accounts.account.AccountStatus;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class PatchAccountUseCaseTest {

    @Mock
    private IAccountRepository accountRepository;

    @Mock
    private IDomainEventPublisher eventPublisher;

    private PatchAccountUseCase useCase() {
        return new PatchAccountUseCase(accountRepository, eventPublisher,
            Clock.fixed(Instant.parse("2026-03-01T10:15:30Z"), ZoneOffset.UTC));
    }

    private Account existing() {
        return Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, "ACTIVE", null);
    }

    @Test
    void shouldApplyOnlyPresentFields() {
        when(accountRepository.findById(AccountId.of("acc-1"))).thenReturn(Mono.just(existing()));
        when(accountRepository.save(any(Account.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(eventPublisher.publishAll(anyList())).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("acc-1", new AccountData(null, null, null, null, "FROZEN")))
            .assertNext(saved -> {
                // Solo status cambia; el resto se conserva.
                assertEquals(AccountStatus.FROZEN, saved.getStatus());
                assertEquals("Ada", saved.getHolderName());
                assertEquals(BigDecimal.TEN, saved.getBalance().amount());
            })
            .verifyComplete();
        verify(eventPublisher).publishAll(anyList());
    }

    @Test
    void shouldApplyBalanceAndOtherFields() {
        when(accountRepository.findById(AccountId.of("acc-1"))).thenReturn(Mono.just(existing()));
        when(accountRepository.save(any(Account.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(eventPublisher.publishAll(anyList())).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("acc-1",
                new AccountData("Ada L.", null, null, BigDecimal.valueOf(50), null)))
            .assertNext(saved -> {
                assertEquals("Ada L.", saved.getHolderName());
                assertEquals(BigDecimal.valueOf(50), saved.getBalance().amount());
            })
            .verifyComplete();
    }

    @Test
    void shouldFailWithNotFoundWhenMissing() {
        when(accountRepository.findById(AccountId.of("missing"))).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("missing", new AccountData(null, null, null, null, null)))
            .expectError(AccountNotFoundException.class)
            .verify();
    }
}
