package co.com.pragma.accounts.usecase.accounts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.model.accounts.account.event.AccountDeleted;
import co.com.pragma.accounts.model.exception.TechnicalException;
import co.com.pragma.accounts.model.shared.DomainEvent;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import co.com.pragma.accounts.ports.accounts.IDomainEventPublisher;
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
class DeleteAccountUseCaseTest {

    @Mock
    private IAccountRepository accountRepository;

    @Mock
    private IDomainEventPublisher eventPublisher;

    private DeleteAccountUseCase useCase() {
        return new DeleteAccountUseCase(accountRepository, eventPublisher,
            Clock.fixed(Instant.parse("2026-03-01T10:15:30Z"), ZoneOffset.UTC));
    }

    @Test
    void shouldDeleteAndPublishAccountDeletedWhenAccountExists() {
        when(accountRepository.findById(AccountId.of("acc-1")))
            .thenReturn(Mono.just(Account.restore("acc-1", null, null, null, null, null, null)));
        when(accountRepository.deleteById(AccountId.of("acc-1"))).thenReturn(Mono.empty());
        when(eventPublisher.publishAll(anyList())).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("acc-1")).verifyComplete();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DomainEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventPublisher).publishAll(captor.capture());
        assertEquals(1, captor.getValue().size());
        assertTrue(captor.getValue().get(0) instanceof AccountDeleted);
    }

    @Test
    void shouldErrorWhenAccountDoesNotExist() {
        when(accountRepository.findById(AccountId.of("missing"))).thenReturn(Mono.empty());

        StepVerifier.create(useCase().execute("missing"))
            .expectError(AccountNotFoundException.class)
            .verify();

        verify(eventPublisher, never()).publishAll(anyList());
    }

    @Test
    void shouldNotPublishWhenDeleteFails() {
        when(accountRepository.findById(AccountId.of("acc-1")))
            .thenReturn(Mono.just(Account.restore("acc-1", null, null, null, null, null, null)));
        when(accountRepository.deleteById(AccountId.of("acc-1")))
            .thenReturn(Mono.error(new TechnicalException("ACC-500-001", "db down", null)));

        StepVerifier.create(useCase().execute("acc-1"))
            .expectError(TechnicalException.class)
            .verify();

        verify(eventPublisher, never()).publishAll(anyList());
    }
}
