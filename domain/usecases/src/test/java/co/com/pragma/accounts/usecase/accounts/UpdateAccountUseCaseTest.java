package co.com.pragma.accounts.usecase.accounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.model.accounts.account.AccountStatus;
import co.com.pragma.accounts.model.accounts.account.event.AccountUpdated;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.shared.DomainEvent;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class UpdateAccountUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:15:30Z");

    @Mock
    private IAccountRepository accountRepository;

    @Mock
    private IDomainEventPublisher eventPublisher;

    private UpdateAccountUseCase useCase() {
        return new UpdateAccountUseCase(accountRepository, eventPublisher, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldPreserveIdCreatedAtAndStatusOnFullReplaceAndPublishAccountUpdated() {
        LocalDateTime created = LocalDateTime.now().minusDays(3);
        Account existing = Account.restore("acc-1", "Old", "old@pragma.co", "SAVINGS", BigDecimal.ONE, "FROZEN", created);
        AccountData replacement = new AccountData("New", "new@pragma.co", "CHECKING", BigDecimal.TEN, null);
        when(accountRepository.findById(AccountId.of("acc-1"))).thenReturn(Mono.just(existing));
        when(accountRepository.save(any(Account.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        when(eventPublisher.publishAll(anyList())).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("acc-1", replacement))
            .assertNext(saved -> {
                assertEquals("acc-1", saved.getId().value());
                assertEquals(created, saved.getCreatedAt());
                assertEquals("New", saved.getHolderName());
                assertEquals(AccountStatus.FROZEN, saved.getStatus());
            })
            .verifyComplete();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DomainEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventPublisher).publishAll(captor.capture());
        assertTrue(captor.getValue().get(0) instanceof AccountUpdated);
        assertEquals("acc-1", captor.getValue().get(0).aggregateId());
    }

    @Test
    void shouldFailWithNotFoundWhenMissing() {
        when(accountRepository.findById(AccountId.of("missing"))).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("missing", new AccountData(null, null, null, null, null)))
            .expectError(AccountNotFoundException.class)
            .verify();

        verify(eventPublisher, never()).publishAll(anyList());
    }

    @Test
    void shouldFailWithValidationErrorForBlankId() {
        StepVerifier.create(useCase().execute(" ", new AccountData(null, null, null, null, null)))
            .expectError(BusinessException.class)
            .verify();
    }

    @Test
    void shouldFailWithValidationErrorWhenReplacementIsInvalidAndNotSave() {
        Account existing = Account.restore("acc-1", "Old", null, "SAVINGS", BigDecimal.ONE, "ACTIVE", null);
        when(accountRepository.findById(AccountId.of("acc-1"))).thenReturn(Mono.just(existing));

        StepVerifier.create(useCase().execute("acc-1", new AccountData("", null, "SAVINGS", BigDecimal.ONE, null)))
            .expectError(BusinessException.class)
            .verify();

        verify(accountRepository, never()).save(any(Account.class));
    }
}
