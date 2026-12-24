package co.com.pragma.accounts.entrypoint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import tools.jackson.databind.json.JsonMapper;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.BianCurrentAccountRoutes;
import co.com.pragma.accounts.application.MainApplication;
import co.com.pragma.accounts.model.accounts.AccountNotFoundException;
import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.usecase.accounts.CreateAccountUseCase;
import co.com.pragma.accounts.usecase.accounts.GetAccountUseCase;
import co.com.pragma.accounts.usecase.accounts.PatchAccountUseCase;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

/**
 * Integracion del perfil BIAN v14 (profile:bian) con contexto Spring real: las rutas
 * oficiales bajo /bian/v14 comparten WebExceptionHandler RFC 7807, cabeceras de seguridad y
 * correlation id con el entry point REST. Con bian.enabled=false el modulo queda inerte.
 */
@SpringBootTest(
    classes = MainApplication.class,
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = {
        "bian.enabled=true",
        "spring.r2dbc.url=r2dbc:h2:mem:///biantestdb;DB_CLOSE_DELAY=-1",
        "spring.r2dbc.username=sa",
        "spring.r2dbc.password="
    }
)
class BianCurrentAccountIntegrationTest {

    @LocalServerPort
    private int port;

    @MockitoBean
    private CreateAccountUseCase createAccountUseCase;

    @MockitoBean
    private PatchAccountUseCase patchAccountUseCase;

    @MockitoBean
    private GetAccountUseCase getAccountUseCase;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    private static Account account() {
        return Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", BigDecimal.TEN, "ACTIVE", null);
    }

    @Test
    void shouldInitiateACurrentAccountFacility() {
        when(createAccountUseCase.execute(any(AccountData.class))).thenReturn(Mono.just(account()));

        client.post().uri("/bian/v14/CurrentAccount/Initiate")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of(
                "CustomerReference", Map.of("ItemInventoryType", "Ada"),
                "AccountType", Map.of("Currentaccounttypevalues", "SAVINGS"),
                "AccountBalance", Map.of("AssetHolding", "10")))
            .exchange()
            .expectStatus().isOk()
            .expectHeader().exists("X-Request-ID")
            .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
            .expectBody()
            .jsonPath("$.CurrentAccountNumber.Account").isEqualTo("acc-1")
            .jsonPath("$.AccountStatus.Accountstatustypevalues").isEqualTo("Enabled");
    }

    @Test
    void shouldRetrieveACurrentAccountFacility() {
        when(getAccountUseCase.execute("acc-1")).thenReturn(Mono.just(account()));

        client.get().uri("/bian/v14/CurrentAccount/acc-1/Retrieve")
            .exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.AccountBalance.AssetHolding").isEqualTo("10");
    }

    @Test
    void shouldReturnRfc7807ProblemWhenTheAccountDoesNotExist() {
        when(getAccountUseCase.execute("missing")).thenReturn(Mono.error(new AccountNotFoundException("missing")));

        client.get().uri("/bian/v14/CurrentAccount/missing/Retrieve")
            .exchange()
            .expectStatus().isNotFound()
            .expectHeader().contentType("application/problem+json")
            .expectBody()
            .jsonPath("$.code").isEqualTo("ACC-404-001")
            .jsonPath("$.metadata.accountId").isEqualTo("missing");
    }

    @Test
    void shouldReturnRfc7807ValidationProblemForAnUnknownBianStatus() {
        client.put().uri("/bian/v14/CurrentAccount/acc-1/Control")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of("AccountStatus", Map.of("Accountstatustypevalues", "Nonsense")))
            .exchange()
            .expectStatus().isBadRequest()
            .expectHeader().contentType("application/problem+json")
            .expectBody()
            .jsonPath("$.code").isEqualTo("ACC-400-001");
    }

    @Test
    void shouldReturnRfc7807ValidationProblemWhenTheBodyIsMissing() {
        client.put().uri("/bian/v14/CurrentAccount/acc-1/Update")
            .contentType(MediaType.APPLICATION_JSON)
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody().jsonPath("$.code").isEqualTo("ACC-400-001");
    }

    @Test
    void shouldDocumentEveryBianRouteInOpenApi() {
        assertThat(documentedOperations().stream().filter(operation -> operation.contains(" /bian/")))
            .containsExactlyInAnyOrderElementsOf(BianCurrentAccountRoutes.ALL.stream()
                .map(route -> route.method() + " " + BianCurrentAccountRoutes.MOUNT_PREFIX + route.path())
                .toList());
    }

    private Set<String> documentedOperations() {
        String document = client.get().uri("/v3/api-docs")
            .exchange()
            .expectStatus().isOk()
            .expectBody(String.class)
            .returnResult()
            .getResponseBody();
        Set<String> operations = new TreeSet<>();
        JsonMapper.builder().build().readTree(document).get("paths").properties().forEach(
            path -> path.getValue().propertyNames().forEach(
                method -> operations.add(method.toUpperCase(Locale.ROOT) + " " + path.getKey())));
        return operations;
    }
}
