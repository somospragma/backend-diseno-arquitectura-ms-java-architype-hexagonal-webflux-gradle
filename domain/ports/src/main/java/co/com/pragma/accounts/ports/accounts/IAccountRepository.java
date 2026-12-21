package co.com.pragma.accounts.ports.accounts;

import co.com.pragma.accounts.model.accounts.AccountSearchCriteria;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Repositorio del agregado Account: recibe y devuelve raices de agregado e
 * ids (value objects). La busqueda por criterios devuelve raices (no hay
 * repositorios para entidades internas).
 */
public interface IAccountRepository {

    /** Inserta o actualiza la cuenta y devuelve el estado persistido. */
    Mono<Account> save(Account account);

    Mono<Account> findById(AccountId id);

    Flux<Account> findAll(int limit);

    Mono<Void> deleteById(AccountId id);

    Mono<Boolean> existsById(AccountId id);

    /** Busqueda por criterios (usada por el metodo HTTP QUERY). */
    Flux<Account> search(AccountSearchCriteria criteria, int limit);
}
