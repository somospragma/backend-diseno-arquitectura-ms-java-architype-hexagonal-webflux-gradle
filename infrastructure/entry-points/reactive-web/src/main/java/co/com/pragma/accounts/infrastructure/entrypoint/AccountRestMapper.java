package co.com.pragma.accounts.infrastructure.entrypoint;

import co.com.pragma.accounts.infrastructure.helpers.masking.DataMasker;
import co.com.pragma.accounts.model.accounts.AccountSearchCriteria;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.model.sensitive.Sensitive;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AccountRestMapper {

    /** POST / PUT: el estado no viaja en el request (lo decide el agregado). */
    default AccountData toData(AccountRequest request) {
        return new AccountData(
            request.holderName(), request.email(), request.accountType(), request.initialBalance(), null);
    }

    /** PATCH: solo los campos presentes se aplican (el agregado ignora nulos/blancos). */
    default AccountData toData(AccountPatchRequest request) {
        return new AccountData(
            request.holderName(), request.email(), request.accountType(), request.balance(), request.status());
    }

    AccountSearchCriteria toCriteria(AccountSearchRequest request);

    /** El email (PII) se enmascara en la respuesta (DSC-O-003): nunca se expone completo. */
    default AccountResponse toResponse(Account account) {
        return new AccountResponse(
            account.getId().value(),
            account.getHolderName(),
            account.getEmail() == null ? null : DataMasker.mask(account.getEmail().value(), Sensitive.Strategy.EMAIL),
            account.getAccountType(),
            account.getBalance() == null ? null : account.getBalance().amount(),
            account.getStatus() == null ? null : account.getStatus().name(),
            account.getCreatedAt());
    }
}
