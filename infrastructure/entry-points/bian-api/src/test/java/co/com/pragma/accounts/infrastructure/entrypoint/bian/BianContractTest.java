package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountIdentificationDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountStatusDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.AccountTypeDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.BalanceDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.CurrentAccountFacilityDto;
import co.com.pragma.accounts.infrastructure.entrypoint.bian.dto.ItemInventoryDto;
import co.com.pragma.accounts.model.accounts.account.event.AccountDeleted;
import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.accounts.account.event.AccountUpdated;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * Test de contrato del perfil BIAN v14 (FIN-O-002, FIN-O-003, FIN-O-005) contra los YAML
 * oficiales fijados en contracts/bian (ver contracts/bian/SOURCE).
 */
class BianContractTest {

    private static Path contractsDir;
    private static Map<String, Object> openApi;
    private static Map<String, Object> asyncApi;

    @BeforeAll
    static void load() throws IOException {
        contractsDir = locateContractsDir();
        openApi = loadYaml(contractsDir.resolve("CurrentAccount.yaml"));
        asyncApi = loadYaml(contractsDir.resolve("asyncapi/CurrentAccount.yaml"));
    }

    // 1. Checksum de los contratos fijados.
    @Test
    @SuppressWarnings("unchecked")
    void pinnedContractsMatchTheChecksumsInSource() throws Exception {
        Map<String, Object> source = loadYaml(contractsDir.resolve("SOURCE"));
        List<Map<String, Object>> files = (List<Map<String, Object>>) source.get("files");

        assertEquals(2, files.size());
        for (Map<String, Object> file : files) {
            Path local = contractsDir.resolve((String) file.get("local"));
            assertEquals(file.get("sha256"), sha256(local), "sha256 distinto para " + local);
        }
    }

    // 2. Rutas: cada ruta expuesta (sin prefijo de montaje) + metodo + operationId existe; ninguna extra.
    @Test
    @SuppressWarnings("unchecked")
    void everyExposedRouteExistsInTheOfficialOpenApi() {
        Map<String, Object> paths = (Map<String, Object>) openApi.get("paths");

        assertEquals(4, BianCurrentAccountRoutes.ALL.size());
        Set<String> distinct = new HashSet<>();
        for (BianCurrentAccountRoutes.Route route : BianCurrentAccountRoutes.ALL) {
            assertTrue(distinct.add(route.method() + " " + route.path()), "ruta duplicada " + route);
            Map<String, Object> pathItem = (Map<String, Object>) paths.get(route.path());
            assertNotNull(pathItem, "ruta inexistente en el YAML: " + route.path());
            Map<String, Object> operation = (Map<String, Object>) pathItem.get(route.method().toLowerCase());
            assertNotNull(operation, "metodo inexistente en el YAML: " + route);
            assertEquals(route.operationId(), operation.get("operationId"));
        }
    }

    // 3. Schemas: cada propiedad de los DTOs existe en el schema oficial correspondiente.
    @Test
    void dtoPropertiesExistInTheOfficialSchemas() {
        assertDtoMatches(CurrentAccountFacilityDto.class, List.of(
            "InitiateCurrentAccountFacility", "UpdateCurrentAccountFacility",
            "ControlCurrentAccountFacility", "RetrieveCurrentAccountFacility"));
        assertDtoMatches(AccountIdentificationDto.class, List.of("AccountIdentification"));
        assertDtoMatches(ItemInventoryDto.class, List.of("ItemInventory"));
        assertDtoMatches(AccountTypeDto.class, List.of("Currentaccounttypevalues"));
        assertDtoMatches(AccountStatusDto.class, List.of("Accountstatustypevalues"));
        assertDtoMatches(BalanceDto.class, List.of("Balance"));
    }

    // 4. Eventos: los canales usados existen en el AsyncAPI y el mapeo es el esperado.
    @Test
    @SuppressWarnings("unchecked")
    void bianEventChannelsExistInTheOfficialAsyncApi() {
        Map<String, Object> channels = (Map<String, Object>) asyncApi.get("channels");

        for (String channel : BianEventMapper.CHANNELS) {
            assertTrue(channels.containsKey(channel), "canal inexistente en el AsyncAPI: " + channel);
        }
        Instant now = Instant.parse("2026-03-01T00:00:00Z");
        assertEquals("CurrentAccountFacility/Created",
            BianEventMapper.channelFor(AccountOpened.of("acc-1", now)).orElseThrow());
        assertEquals("CurrentAccountFacility/Updated",
            BianEventMapper.channelFor(AccountUpdated.of("acc-1", now)).orElseThrow());
        assertTrue(BianEventMapper.channelFor(AccountDeleted.of("acc-1", now)).isEmpty());
    }

    @SuppressWarnings("unchecked")
    private static void assertDtoMatches(Class<?> dto, List<String> schemaNames) {
        Map<String, Object> components = (Map<String, Object>) openApi.get("components");
        Map<String, Object> schemas = (Map<String, Object>) components.get("schemas");
        assertTrue(dto.isRecord());
        for (String schemaName : schemaNames) {
            Map<String, Object> schema = (Map<String, Object>) schemas.get(schemaName);
            assertNotNull(schema, "schema inexistente: " + schemaName);
            Set<String> officialProperties = ((Map<String, Object>) schema.get("properties")).keySet();
            for (RecordComponent component : dto.getRecordComponents()) {
                // @JsonProperty no declara RECORD_COMPONENT en su @Target: Java lo propaga al accessor
                // (y al campo/parametro), no al RecordComponent. Se lee del accessor.
                JsonProperty property = component.getAccessor().getAnnotation(JsonProperty.class);
                assertNotNull(property, dto.getSimpleName() + "." + component.getName() + " sin @JsonProperty");
                assertTrue(officialProperties.contains(property.value()),
                    property.value() + " no existe en el schema oficial " + schemaName);
            }
        }
    }

    private static Path locateContractsDir() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.exists(dir.resolve("contracts/bian/SOURCE"))) {
            dir = dir.getParent();
        }
        assertNotNull(dir, "no se encontro contracts/bian/SOURCE subiendo desde el directorio de trabajo");
        return dir.resolve("contracts/bian");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadYaml(Path file) throws IOException {
        LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(50_000_000);
        options.setMaxAliasesForCollections(1_000);
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return new Yaml(options).load(reader);
        }
    }

    private static String sha256(Path file) throws IOException, NoSuchAlgorithmException {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
        StringBuilder hex = new StringBuilder();
        for (byte b : hash) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
