package co.com.pragma.accounts.infrastructure.entrypoint.bian;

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
