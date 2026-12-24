package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springdoc.core.annotations.RouterOperation;
import org.springdoc.core.annotations.RouterOperations;
import org.springframework.web.bind.annotation.RequestMethod;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.CurrentAccountFacilityDto;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

/**
 * Enrutamiento reactivo (RouterFunction, no @RestController) del perfil BIAN v14. Expone SOLO
 * las 4 operaciones oficiales del CR CurrentAccountFacility bajo {@code /bian/v14}.
 * Se activa con {@code bian.enabled=true}; sin la propiedad el modulo queda inerte.
 */
@Configuration
@ConditionalOnProperty(prefix = "bian", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class BianCurrentAccountRouter {

    private final BianCurrentAccountHandler handler;

    @Bean
    @RouterOperations({
        @RouterOperation(path = BianCurrentAccountRoutes.MOUNT_PREFIX
            + "/CurrentAccount/Initiate", method = RequestMethod.POST,
            operation = @Operation(
                operationId = "CurrentAccountFacility/Initiate",
                summary = "Initiate",
                requestBody = @RequestBody(required = true, content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class))),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class))))),
        @RouterOperation(path = BianCurrentAccountRoutes.MOUNT_PREFIX
            + "/CurrentAccount/{currentaccountid}/Update", method = RequestMethod.PUT,
            operation = @Operation(
                operationId = "CurrentAccountFacility/Update",
                summary = "Update",
                parameters = @Parameter(name = "currentaccountid", in = ParameterIn.PATH, required = true),
                requestBody = @RequestBody(required = true, content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class))),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class))))),
        @RouterOperation(path = BianCurrentAccountRoutes.MOUNT_PREFIX
            + "/CurrentAccount/{currentaccountid}/Control", method = RequestMethod.PUT,
            operation = @Operation(
                operationId = "CurrentAccountFacility/Control",
                summary = "Control",
                parameters = @Parameter(name = "currentaccountid", in = ParameterIn.PATH, required = true),
                requestBody = @RequestBody(required = true, content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class))),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class))))),
        @RouterOperation(path = BianCurrentAccountRoutes.MOUNT_PREFIX
            + "/CurrentAccount/{currentaccountid}/Retrieve", method = RequestMethod.GET,
            operation = @Operation(
                operationId = "CurrentAccountFacility/Retrieve",
                summary = "Retrieve",
                parameters = @Parameter(name = "currentaccountid", in = ParameterIn.PATH, required = true),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = CurrentAccountFacilityDto.class)))))
    })
    public RouterFunction<ServerResponse> bianCurrentAccountRoutes() {
        return RouterFunctions.route()
            .path(BianCurrentAccountRoutes.MOUNT_PREFIX, builder -> builder
                .POST(BianCurrentAccountRoutes.INITIATE.path(), handler::initiate)
                .PUT(BianCurrentAccountRoutes.UPDATE.path(), handler::update)
                .PUT(BianCurrentAccountRoutes.CONTROL.path(), handler::control)
                .GET(BianCurrentAccountRoutes.RETRIEVE.path(), handler::retrieve)
            )
            .build();
    }
}
