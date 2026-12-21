package co.com.pragma.accounts.usecase.accounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountStatus;
import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.exception.TechnicalException;
import co.com.pragma.accounts.model.shared.DomainEvent;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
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
class CreateAccountUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:15:30Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private IAccountRepository accountRepository;

    @Mock
    private IDomainEventPublisher eventPublisher;

    private AccountData input() {
        return new AccountData("Ada Lovelace", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, null);
    }

    @Test
    void shouldOpenActiveAccountPersistItAndPublishAccountOpened() {
        when(accountRepository.save(any(Account.class)))
            .thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        when(eventPublisher.publishAll(anyList())).thenReturn(Mono.empty());
        CreateAccountUseCase useCase = new CreateAccountUseCase(accountRepository, eventPublisher, clock);

        StepVerifier.create(useCase.execute(input()))
            .assertNext(saved -> {
                assertEquals(AccountStatus.ACTIVE, saved.getStatus());
                assertNotNull(saved.getCreatedAt());
                assertEquals("Ada Lovelace", saved.getHolderName());
                assertNotNull(saved.getId());
            })
            .verifyComplete();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DomainEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventPublisher).publishAll(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertTrue(captor.getValue().get(0) instanceof AccountOpened);
        assertEquals(NOW, captor.getValue().get(0).occurredAt());
    }

    @Test
    void shouldNotPublishEventsWhenSaveFails() {
        when(accountRepository.save(any(Account.class)))
            .thenReturn(Mono.error(new TechnicalException("ACC-500-001", "db down", null)));
        CreateAccountUseCase useCase = new CreateAccountUseCase(accountRepository, eventPublisher, clock);

        StepVerifier.create(useCase.execute(input()))
            .expectError(TechnicalException.class)
            .verify();

        verify(eventPublisher, never()).publishAll(anyList());
    }

    @Test
    void shouldFailWithValidationErrorForInvalidData() {
        CreateAccountUseCase useCase = new CreateAccountUseCase(accountRepository, eventPublisher, clock);

        StepVerifier.create(useCase.execute(new AccountData(" ", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, null)))
            .expectError(BusinessException.class)
            .verify();

        verify(accountRepository, never()).save(any(Account.class));
    }
}
