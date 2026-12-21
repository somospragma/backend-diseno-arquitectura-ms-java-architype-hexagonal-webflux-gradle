package co.com.pragma.accounts.infrastructure.persistence;

import co.com.pragma.accounts.model.accounts.AccountSearchCriteria;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountId;
import co.com.pragma.accounts.ports.accounts.IAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
@RequiredArgsConstructor
public class AccountR2dbcAdapter implements IAccountRepository {

    private final AccountR2dbcRepository r2dbcRepository;
    private final R2dbcEntityTemplate template;
    private final AccountEntityMapper mapper;

    /**
     * El id lo genera el dominio (AccountId.generate), asi que Spring Data no puede
     * distinguir INSERT de UPDATE por id nulo: se consulta la existencia y se usa
     * insert explicito para cuentas nuevas.
     */
    @Override
    public Mono<Account> save(Account account) {
        AccountEntity entity = mapper.toEntity(account);
        return r2dbcRepository.existsById(entity.getId())
            .flatMap(exists -> persist(entity, exists))
            .map(mapper::toModel);
    }

    private Mono<AccountEntity> persist(AccountEntity entity, boolean exists) {
        if (exists) {
            return r2dbcRepository.save(entity);
        }
        return template.insert(entity);
    }

    @Override
    public Mono<Account> findById(AccountId id) {
        return r2dbcRepository.findById(id.value())
            .map(mapper::toModel);
    }

    @Override
    public Flux<Account> findAll(int limit) {
        // Paginacion con tope real en la consulta (DAT-O-005): nunca traer la
        // tabla completa a memoria. El limite se aplica en SQL, no en el pipeline.
        return r2dbcRepository.findAllWithLimit(limit)
            .map(mapper::toModel);
    }

    @Override
    public Mono<Void> deleteById(AccountId id) {
        return r2dbcRepository.deleteById(id.value());
    }

    @Override
    public Mono<Boolean> existsById(AccountId id) {
        return r2dbcRepository.existsById(id.value());
    }

    @Override
    public Flux<Account> search(AccountSearchCriteria criteria, int limit) {
        return r2dbcRepository.search(
                criteria.status(), criteria.accountType(), criteria.holderName(), limit)
            .map(mapper::toModel);
    }
}
