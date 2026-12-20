package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.com.pragma.accounts.model.accounts.account.Account;
import co.com.pragma.accounts.model.accounts.account.AccountData;
import co.com.pragma.accounts.usecase.accounts.CreateAccountUseCase;
import co.com.pragma.accounts.usecase.accounts.GetAccountUseCase;
import co.com.pragma.accounts.usecase.accounts.PatchAccountUseCase;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

/**
 * Test del router BIAN con WebTestClient enlazado a la RouterFunction (sin contexto Spring).
 * Las rutas se montan bajo /bian/v14; los errores de dominio los cubre el test de integracion
 * de app-service (WebExceptionHandler RFC 7807 global).
 */
class BianCurrentAccountRouterTest {

    private static final String PREFIX = BianCurrentAccountRoutes.MOUNT_PREFIX;

    private CreateAccountUseCase createUseCase;
    private PatchAccountUseCase patchUseCase;
    private GetAccountUseCase getUseCase;
    private WebTestClient client;

    @BeforeEach
    void setUp() {
        createUseCase = mock(CreateAccountUseCase.class);
        patchUseCase = mock(PatchAccountUseCase.class);
        getUseCase = mock(GetAccountUseCase.class);
        BianCurrentAccountHandler handler = new BianCurrentAccountHandler(createUseCase, patchUseCase, getUseCase);
        RouterFunction<ServerResponse> routes = new BianCurrentAccountRouter(handler).bianCurrentAccountRoutes();
        client = WebTestClient.bindToRouterFunction(routes).build();
    }

    private Account account(String status) {
        return Account.restore("acc-1", "Ada", "ada@pragma.co", "SAVINGS", new BigDecimal("10.50"), status, null);
    }

    @Test
    void initiateShouldCreateAnAccountAndReturnTheBianView() {
        when(createUseCase.execute(any(AccountData.class))).thenReturn(Mono.just(account("ACTIVE")));

        client.post().uri(PREFIX + "/CurrentAccount/Initiate")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of(
                "CustomerReference", Map.of("ItemInventoryType", "Ada"),
                "AccountType", Map.of("Currentaccounttypevalues", "PersonalCurrentAccount"),
                "AccountCurrency", "COP",
                "AccountBalance", Map.of("AssetHolding", "10.50")))
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.CurrentAccountNumber.Account").isEqualTo("acc-1")
            .jsonPath("$.CustomerReference.ItemInventoryType").isEqualTo("Ada")
            .jsonPath("$.AccountBalance.AssetHolding").isEqualTo("10.50")
            .jsonPath("$.AccountStatus.Accountstatustypevalues").isEqualTo("Enabled");

        verify(createUseCase).execute(
            new AccountData("Ada", null, "PersonalCurrentAccount", new BigDecimal("10.50"), null));
    }

    @Test
    void updateShouldPatchTheAccountWithThePathId() {
        when(patchUseCase.execute(eq("acc-1"), any(AccountData.class))).thenReturn(Mono.just(account("ACTIVE")));

        client.put().uri(PREFIX + "/CurrentAccount/acc-1/Update")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of("CustomerReference", Map.of("ItemInventoryType", "Ada L.")))
            .exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.CurrentAccountNumber.Account").isEqualTo("acc-1");

        verify(patchUseCase).execute("acc-1", new AccountData("Ada L.", null, null, null, null));
    }

    @Test
    void controlShouldChangeOnlyTheStatus() {
        when(patchUseCase.execute(eq("acc-1"), any(AccountData.class))).thenReturn(Mono.just(account("FROZEN")));

        client.put().uri(PREFIX + "/CurrentAccount/acc-1/Control")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(Map.of("AccountStatus", Map.of("Accountstatustypevalues", "Disabled")))
            .exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.AccountStatus.Accountstatustypevalues").isEqualTo("Disabled");

        verify(patchUseCase).execute("acc-1", new AccountData(null, null, null, null, "INACTIVE"));
    }

    @Test
    void retrieveShouldReturnTheBianView() {
        when(getUseCase.execute("acc-1")).thenReturn(Mono.just(account("ACTIVE")));

        client.get().uri(PREFIX + "/CurrentAccount/acc-1/Retrieve")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.CurrentAccountNumber.Account").isEqualTo("acc-1")
            .jsonPath("$.AccountType.Currentaccounttypevalues").isEqualTo("SAVINGS");
    }

    @Test
    void shouldNotExposeAnyRouteOutsideTheOfficialOnes() {
        client.get().uri(PREFIX + "/CurrentAccount/acc-1/Interest/i-1/Retrieve").exchange().expectStatus().isNotFound();
        client.get().uri("/CurrentAccount/acc-1/Retrieve").exchange().expectStatus().isNotFound();
        client.post().uri(PREFIX + "/CurrentAccount/Retrieve").exchange().expectStatus().isNotFound();
    }
}
