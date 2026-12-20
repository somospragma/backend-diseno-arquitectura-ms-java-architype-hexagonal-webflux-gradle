package co.com.pragma.accounts.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.AccountSearchCriteria;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.model.accounts.account.AccountStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.Mockito;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class AccountR2dbcAdapterTest {

    private final AccountR2dbcRepository repo = Mockito.mock(AccountR2dbcRepository.class);
    private final R2dbcEntityTemplate template = Mockito.mock(R2dbcEntityTemplate.class);
    private final AccountEntityMapper mapper = Mappers.getMapper(AccountEntityMapper.class);
    private final AccountR2dbcAdapter adapter = new AccountR2dbcAdapter(repo, template, mapper);

    private AccountEntity entity(String id) {
        return AccountEntity.builder().id(id).holderName("Ada").email("a@pragma.co")
            .accountType("SAVINGS").balance(BigDecimal.TEN).status("ACTIVE")
            .createdAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
    }

    private Account account(String id) {
        return Account.restore(id, "Ada", "a@pragma.co", "SAVINGS", BigDecimal.TEN, "ACTIVE", null);
    }

    @Test
    void shouldInsertNewAccount() {
        when(repo.existsById("acc-1")).thenReturn(Mono.just(false));
        when(template.insert(any(AccountEntity.class))).thenReturn(Mono.just(entity("acc-1")));

        StepVerifier.create(adapter.save(account("acc-1")))
            .assertNext(a -> assertEquals("acc-1", a.getId().value()))
            .verifyComplete();
        verify(repo, never()).save(any(AccountEntity.class));
    }

    @Test
    void shouldUpdateExistingAccount() {
        when(repo.existsById("acc-1")).thenReturn(Mono.just(true));
        when(repo.save(any(AccountEntity.class))).thenReturn(Mono.just(entity("acc-1")));

        StepVerifier.create(adapter.save(account("acc-1")))
            .assertNext(a -> assertEquals("acc-1", a.getId().value()))
            .verifyComplete();
        verify(template, never()).insert(any(AccountEntity.class));
    }

    @Test
    void shouldFindById() {
        when(repo.findById("acc-1")).thenReturn(Mono.just(entity("acc-1")));

        StepVerifier.create(adapter.findById(AccountId.of("acc-1")))
            .assertNext(a -> assertEquals("Ada", a.getHolderName()))
            .verifyComplete();
    }

    @Test
    void shouldFindAllWithLimit() {
        when(repo.findAllWithLimit(anyInt())).thenReturn(Flux.just(entity("acc-1"), entity("acc-2")));

        StepVerifier.create(adapter.findAll(10))
            .expectNextCount(2)
            .verifyComplete();
    }

    @Test
    void shouldDeleteById() {
        when(repo.deleteById(anyString())).thenReturn(Mono.empty());

        StepVerifier.create(adapter.deleteById(AccountId.of("acc-1"))).verifyComplete();
    }

    @Test
    void shouldCheckExistsById() {
        when(repo.existsById("acc-1")).thenReturn(Mono.just(true));

        StepVerifier.create(adapter.existsById(AccountId.of("acc-1"))).expectNext(true).verifyComplete();
    }

    @Test
    void shouldSearchByCriteria() {
        when(repo.search(anyString(), anyString(), any(), anyInt()))
            .thenReturn(Flux.just(entity("acc-1")));
        var criteria = new AccountSearchCriteria("ACTIVE", "SAVINGS", null);

        StepVerifier.create(adapter.search(criteria, 10))
            .assertNext(a -> assertEquals("acc-1", a.getId().value()))
            .verifyComplete();
    }

    @Test
    void mapperShouldRoundTripAggregateWithoutEvents() {
        Account opened = Account.open(
            new AccountData("Ada", "ada@pragma.co", "SAVINGS", new BigDecimal("12.50"), null), Instant.parse("2026-01-01T00:00:00Z"));

        AccountEntity mapped = mapper.toEntity(opened);
        Account restored = mapper.toModel(mapped);

        assertEquals(opened.getId().value(), mapped.getId());
        assertEquals("ada@pragma.co", mapped.getEmail());
        assertEquals(new BigDecimal("12.50"), mapped.getBalance());
        assertEquals("ACTIVE", mapped.getStatus());
        assertEquals(opened, restored);
        assertEquals(AccountStatus.ACTIVE, restored.getStatus());
        assertTrue(restored.pullEvents().isEmpty(), "restore no debe registrar eventos");
    }

    @Test
    void mapperShouldHandleNullableFieldsAndNullInput() {
        Account sparse = Account.restore("acc-9", null, null, null, null, null, null);

        AccountEntity mapped = mapper.toEntity(sparse);

        assertEquals("acc-9", mapped.getId());
        assertNull(mapped.getEmail());
        assertNull(mapped.getBalance());
        assertNull(mapped.getStatus());
        assertNull(mapper.toModel(null));
    }
}
