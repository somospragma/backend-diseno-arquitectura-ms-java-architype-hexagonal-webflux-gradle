# Perfiles opcionales: BIAN v14 e ISO 20022

Ambos perfiles son **opcionales y borrables**. Están inertes por defecto (`bian.enabled` / `iso20022.enabled` ausentes),
no cambian el contrato HTTP base (`/api/v1/accounts...`) ni el esquema de mensajes, y las líneas de build que los
registran están marcadas con el comentario `profile:bian` / `profile:iso20022`.

Decisión de materialización: el ejemplo base usa los nombres del glosario (`Account`). El perfil BIAN se aplica con un
paso de generación que renombra el dominio a los nombres del service domain (`scripts/apply-bian-profile.py`); el
perfil ISO 20022 es un adaptador de infraestructura (capa anticorrupción) que el dominio nunca importa.

## Perfil BIAN v14 (Service Domain `CurrentAccount`)

### Archivos y módulos
| Ruta | Contenido |
|------|-----------|
| `infrastructure/entry-points/bian-api/` | Módulo Gradle: router (`RouterFunction`), handler, mapper, DTOs, `BianEventMapper` y tests (contrato, mapper, router) |
| `contracts/bian/` | `CurrentAccount.yaml` (OpenAPI), `asyncapi/CurrentAccount.yaml` (AsyncAPI 3.0) y `SOURCE` (repo, commit, sha256) |
| `application/app-service/src/test/java/co/com/pragma/accounts/entrypoint/BianCurrentAccountIntegrationTest.java` | Integración con contexto Spring (RFC 7807, cabeceras de seguridad) |
| `scripts/apply-bian-profile.py` | Renombre del dominio a nombres BIAN sobre una copia del arquetipo |
| `scripts/bian-fetch.sh` | Descarga un commit del repo oficial y regenera `contracts/bian/SOURCE` |
| `docs/bian.md` | Tabla operación/ruta/caso de uso/estado y fuente fijada |
| `settings.gradle.kts` | Línea `":infrastructure:entry-points:bian-api"` (marcada `profile:bian`) |
| `application/app-service/build.gradle.kts` | `implementation(project(":infrastructure:entry-points:bian-api"))` (marcada `profile:bian`) |
| `gradle/libs.versions.toml` | Entrada `snakeyaml` (solo la usa el test de contrato) |

### Activar
1. `bian.enabled=true` (variable `BIAN_ENABLED=true` o `application.yml`). Las rutas quedan bajo `/bian/v14`.
2. Opcional: generar la variante con nombres BIAN sobre una **copia**:
   `python3 scripts/apply-bian-profile.py --target ../mi-copia` (agregue `--keep-rest` para conservar el REST simple).
   Use `--dry-run` para ver los cambios sin escribir. Mapa de renombre en `docs/bian-rename-map.md` (generado).

### Borrar
1. Borre `infrastructure/entry-points/bian-api/`, `contracts/bian/`, `docs/bian.md`, `scripts/apply-bian-profile.py`,
   `scripts/bian-fetch.sh` y `BianCurrentAccountIntegrationTest.java`.
2. Quite las dos líneas marcadas `profile:bian` (settings y build de app-service) y la entrada `snakeyaml` del catálogo.
3. Quite el paso de CI `BIAN profile` de `.github/workflows/ci.yml`.

## Perfil ISO 20022 (camt.053.001.13 por defecto, camt.053.001.08 soportada)

Mensaje saliente: **camt.053.001.13** (versión por defecto) con Prowide (`MxCamt05300113`); la **camt.053.001.08**
(`MxCamt05300108`) sigue soportada para clientes CBPR+. Los campos que usa el arquetipo (`GrpHdr/MsgId`, `GrpHdr/CreDtTm`,
`Stmt/Id`, `Stmt/Acct/Id/IBAN`, `Stmt/Bal` con `Tp/CdOrPrtry/Cd`, `Amt@Ccy`, `CdtDbtInd`, `Dt/Dt`) son estructuralmente
iguales en ambas: solo cambian el namespace (`urn:iso:std:iso:20022:tech:xsd:camt.053.001.13` vs `.08`) y los tipos
envolventes de Prowide, por lo que hay **un solo código parametrizado** por `Camt053Version`.

### Archivos y módulos
| Ruta | Contenido |
|------|-----------|
| `infrastructure/driven-adapters/iso20022/` | Módulo Gradle: `Camt053Version`, `Camt053Properties`, `Camt053Mapper`, `Iso20022BalanceStatementAdapter`, `Iso20022XsdValidator`, `Iso20022Config` y tests (mapper, adaptador, round-trip jqwik, XSD) |
| `domain/model/src/main/java/co/com/pragma/accounts/model/accounts/BalanceStatement.java` | Value object `BalanceStatement(Iban, MonetaryAmount, LocalDate)` |
| `domain/ports/src/main/java/co/com/pragma/accounts/ports/accounts/IBalanceStatementGateway.java` | Puerto de salida `emit(BalanceStatement)` |
| `contracts/iso20022/` | XSD oficiales `camt.053.001.13.xsd` y `camt.053.001.08.xsd`, `SOURCE` (origen y sha256) y `README.md` (cómo actualizarlos) |
| `settings.gradle.kts` | Línea `":infrastructure:driven-adapters:iso20022"` (marcada `profile:iso20022`) |
| `application/app-service/build.gradle.kts` | `implementation(project(":infrastructure:driven-adapters:iso20022"))` (marcada `profile:iso20022`) |
| `gradle/libs.versions.toml` | Entrada `prowide-iso20022` |

Los value objects financieros (`CurrencyCode`, `MonetaryAmount`, `Iban`, `Bic`) viven en el shared kernel del dominio y
**no** pertenecen al perfil: se conservan al borrarlo.

### Activar
`iso20022.enabled=true`. La versión de camt.053 sale de `iso20022.camt053.version` (`13` por defecto, `08`); se valida al
arrancar (`Camt053Properties`) y un valor no soportado impide el arranque.

| Propiedad | Default | Descripción |
|-----------|---------|-------------|
| `iso20022.enabled` | (ausente) | `true` activa el perfil |
| `iso20022.camt053.version` | `13` | Versión de camt.053 a emitir y leer: `13` o `08` |

**XSD oficiales**: ya no es una tarea humana. Están versionados en `contracts/iso20022/` (sha256 en `SOURCE`); el build los
copia al classpath del módulo bajo `iso20022/xsd/` y `Iso20022XsdValidator` carga el de la versión configurada (el parseo y
la validación corren en `Schedulers.boundedElastic()`). `Camt053OfficialXsdTest` valida el XML generado contra v13 y v08 y
solo se omite (`assumeTrue`) si el recurso faltara en el classpath; `Camt053ChecksumTest` verifica el sha256 de los XSD.

Prowide `SRU2025-10.4.0` (misma versión en Gradle y Maven) contiene `MxCamt05300113` y `MxCamt05300108`; el mapper usa
Prowide para ambas versiones, sin mapeo por namespace sobre XML.

### Borrar
1. Borre `infrastructure/driven-adapters/iso20022/`, `contracts/iso20022/`, `BalanceStatement.java`,
   `IBalanceStatementGateway.java`, el test `balanceStatementRequiresAllFields` de `AccountValueObjectsTest` y
   `domainMustNotKnowTheIso20022Library` de `DddArchitectureTest` (opcional).
2. Quite las dos líneas marcadas `profile:iso20022` y la entrada `prowide-iso20022` del catálogo.

## Etapas del perfil ISO 20022
- Etapa 1 (esta): tipos ISO de Prowide (`pw-iso20022`) para el subconjunto de camt.053.001.13 y camt.053.001.08.
- Etapa 2 (evolución): validar siempre contra el XSD oficial y ampliar el subconjunto de campos.
