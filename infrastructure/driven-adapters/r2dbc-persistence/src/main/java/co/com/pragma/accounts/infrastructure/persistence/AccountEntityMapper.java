package co.com.pragma.accounts.infrastructure.persistence;

import co.com.pragma.accounts.model.accounts.account.Account;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Mapper agregado <-> entidad de persistencia. La entidad (infraestructura) usa
 * tipos primitivos; el agregado se rehidrata con {@link Account#restore}, que
 * no registra eventos de dominio.
 */
@Mapper(componentModel = "spring")
public interface AccountEntityMapper {

    default Account toModel(AccountEntity entity) {
        if (entity == null) {
            return null;
        }
        return Account.restore(
            entity.getId(),
            entity.getHolderName(),
            entity.getEmail(),
            entity.getAccountType(),
            entity.getBalance(),
            entity.getStatus(),
            entity.getCreatedAt());
    }

    @Mapping(target = "id", expression = "java(model.getId().value())")
    @Mapping(target = "email", expression = "java(model.getEmail() == null ? null : model.getEmail().value())")
    @Mapping(target = "balance", expression = "java(model.getBalance() == null ? null : model.getBalance().amount())")
    @Mapping(target = "status", expression = "java(model.getStatus() == null ? null : model.getStatus().name())")
    AccountEntity toEntity(Account model);
}
