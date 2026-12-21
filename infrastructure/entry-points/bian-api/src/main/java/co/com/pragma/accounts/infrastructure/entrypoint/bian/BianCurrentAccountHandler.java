package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.CurrentAccountFacilityDto;
import co.com.pragma.accounts.usecase.accounts.CreateAccountUseCase;
import co.com.pragma.accounts.usecase.accounts.GetAccountUseCase;
import co.com.pragma.accounts.usecase.accounts.PatchAccountUseCase;
import co.com.pragma.accounts.model.shared.DomainValidation;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

/**
 * Handler reactivo del perfil BIAN (CR CurrentAccountFacility). Solo traduce BIAN <-> dominio
 * y delega en los casos de uso existentes; los errores de dominio los traduce a RFC 7807
 * el mismo {@code WebExceptionHandler} global del entry point REST.
 * Operacion BIAN -> caso de uso: Initiate=Create, Update=Patch, Control=Patch (solo estado),
 * Retrieve=Get.
 */
@Component
@ConditionalOnProperty(prefix = "bian", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class BianCurrentAccountHandler {

    private final CreateAccountUseCase createAccountUseCase;
    private final PatchAccountUseCase patchAccountUseCase;
    private final GetAccountUseCase getAccountUseCase;

    public Mono<ServerResponse> initiate(ServerRequest request) {
        return request.bodyToMono(CurrentAccountFacilityDto.class)
            .map(BianCurrentAccountMapper::toAccountData)
            .switchIfEmpty(Mono.error(() -> DomainValidation.invalid("body", "Request body is required")))
            .flatMap(createAccountUseCase::execute)
            .map(BianCurrentAccountMapper::toDto)
            .flatMap(dto -> ServerResponse.ok().bodyValue(dto));
    }

    public Mono<ServerResponse> update(ServerRequest request) {
        String id = request.pathVariable(BianCurrentAccountRoutes.ID_VARIABLE);
        return request.bodyToMono(CurrentAccountFacilityDto.class)
            .map(BianCurrentAccountMapper::toAccountData)
            .switchIfEmpty(Mono.error(() -> DomainValidation.invalid("body", "Request body is required")))
            .flatMap(data -> patchAccountUseCase.execute(id, data))
            .map(BianCurrentAccountMapper::toDto)
            .flatMap(dto -> ServerResponse.ok().bodyValue(dto));
    }

    public Mono<ServerResponse> control(ServerRequest request) {
        String id = request.pathVariable(BianCurrentAccountRoutes.ID_VARIABLE);
        return request.bodyToMono(CurrentAccountFacilityDto.class)
            .map(BianCurrentAccountMapper::toControlData)
            .switchIfEmpty(Mono.error(() -> DomainValidation.invalid("body", "Request body is required")))
            .flatMap(data -> patchAccountUseCase.execute(id, data))
            .map(BianCurrentAccountMapper::toDto)
            .flatMap(dto -> ServerResponse.ok().bodyValue(dto));
    }

    public Mono<ServerResponse> retrieve(ServerRequest request) {
        String id = request.pathVariable(BianCurrentAccountRoutes.ID_VARIABLE);
        return getAccountUseCase.execute(id)
            .map(BianCurrentAccountMapper::toDto)
            .flatMap(dto -> ServerResponse.ok().bodyValue(dto));
    }
}
