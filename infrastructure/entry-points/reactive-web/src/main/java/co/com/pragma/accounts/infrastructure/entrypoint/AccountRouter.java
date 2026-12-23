package co.com.pragma.accounts.infrastructure.entrypoint;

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
import io.swagger.v3.oas.annotations.media.ArraySchema;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.server.RequestPredicate;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

/**
 * Enrutamiento reactivo que ejemplifica TODOS los metodos HTTP sobre el recurso
 * accounts: GET, POST, PUT, PATCH, DELETE y el metodo QUERY (busqueda con body,
 * IETF HTTP QUERY). QUERY no tiene atajo en RouterFunctions, por eso se declara
 * con un predicado propio.
 */
@Configuration
@RequiredArgsConstructor
public class AccountRouter {
    private static final String SEARCH_PATH = "/api/v1/accounts/search";

    // Predicado propio a proposito: springdoc interpreta method(QUERY) al armar el documento
    // OpenAPI y /v3/api-docs responde 500. Los predicados que no reconoce los ignora.
    private static final RequestPredicate QUERY_ON_SEARCH_PATH = request ->
        "QUERY".equals(request.method().name()) && SEARCH_PATH.equals(request.path());

    private final AccountHandler handler;

    // springdoc no describe por si solo las rutas funcionales: cada ruta nueva se declara aqui.
    // QUERY no aparece porque OpenAPI no tiene una operacion para ese metodo.
    @Bean
    @RouterOperations({
        @RouterOperation(path = "/api/v1/accounts", method = RequestMethod.GET,
            operation = @Operation(
                operationId = "listAccounts",
                summary = "Lista cuentas",
                parameters = @Parameter(name = "size", in = ParameterIn.QUERY, schema = @Schema(type = "integer")),
                responses = @ApiResponse(responseCode = "200",
                    content = @Content(array = @ArraySchema(schema = @Schema(implementation = AccountResponse.class)))))),
        @RouterOperation(path = "/api/v1/accounts/{id}", method = RequestMethod.GET,
            operation = @Operation(
                operationId = "findAccount",
                summary = "Consulta una cuenta",
                parameters = @Parameter(name = "id", in = ParameterIn.PATH, required = true),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = AccountResponse.class))))),
        @RouterOperation(path = "/api/v1/accounts", method = RequestMethod.POST,
            operation = @Operation(
                operationId = "createAccount",
                summary = "Crea una cuenta",
                requestBody = @RequestBody(required = true, content = @Content(schema = @Schema(implementation = AccountRequest.class))),
                responses = @ApiResponse(responseCode = "201", content = @Content(schema = @Schema(implementation = AccountResponse.class))))),
        @RouterOperation(path = "/api/v1/accounts/{id}", method = RequestMethod.PUT,
            operation = @Operation(
                operationId = "replaceAccount",
                summary = "Reemplaza una cuenta",
                parameters = @Parameter(name = "id", in = ParameterIn.PATH, required = true),
                requestBody = @RequestBody(required = true, content = @Content(schema = @Schema(implementation = AccountRequest.class))),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = AccountResponse.class))))),
        @RouterOperation(path = "/api/v1/accounts/{id}", method = RequestMethod.PATCH,
            operation = @Operation(
                operationId = "updateAccount",
                summary = "Actualiza parcialmente una cuenta",
                parameters = @Parameter(name = "id", in = ParameterIn.PATH, required = true),
                requestBody = @RequestBody(required = true, content = @Content(schema = @Schema(implementation = AccountPatchRequest.class))),
                responses = @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(implementation = AccountResponse.class))))),
        @RouterOperation(path = "/api/v1/accounts/{id}", method = RequestMethod.DELETE,
            operation = @Operation(
                operationId = "deleteAccount",
                summary = "Elimina una cuenta",
                parameters = @Parameter(name = "id", in = ParameterIn.PATH, required = true),
                responses = @ApiResponse(responseCode = "204")))
    })
    public RouterFunction<ServerResponse> accountRoutes() {
        return RouterFunctions.route()
            .path("/api/v1/accounts", builder -> builder
                .GET("", handler::findAll)
                .GET("/{id}", handler::findById)
                .POST("", handler::create)
                .PUT("/{id}", handler::update)
                .PATCH("/{id}", handler::patch)
                .DELETE("/{id}", handler::delete)
            )
            // HTTP QUERY: busqueda con body sobre la coleccion.
            .route(QUERY_ON_SEARCH_PATH, handler::search)
            .build();
    }
}
