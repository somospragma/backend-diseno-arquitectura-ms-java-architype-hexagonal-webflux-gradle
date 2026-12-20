# Perfil BIAN v14: Service Domain CurrentAccount

Perfil opcional (`profile:bian`). Ver `docs/profiles.md` para activar o borrar.

## Fuente fijada
Contratos oficiales en `contracts/bian/` (NO se descargan de nuevo en cada build):

- `CurrentAccount.yaml` (OpenAPI 3) y `asyncapi/CurrentAccount.yaml` (AsyncAPI 3.0).
- `SOURCE`: repositorio `https://github.com/bian-official/public`, release 14.0.0, commit
  `d8f05a0ed600c6574f3d3bcaba031997900c03d8` y sha256 de cada archivo. El test de contrato verifica el checksum.

Actualizar: `scripts/bian-fetch.sh <commit-sha>` descarga ambos archivos y regenera `SOURCE`; luego corra los tests.

## Alcance
- **Service Domain (SD)**: `CurrentAccount`.
- **Control Record (CR) implementado**: `CurrentAccountFacility` (el agregado `Account` del dominio).
- **Behavior Qualifiers (BQ) NO implementados** (por defecto): AmountBlock, Booking, Charge, DebitandCredit, Deposit,
  Interest, IssuedDevice, Payment, Sweep.

## Operaciones (prefijo de montaje `/bian/v14`)
| Operación BIAN (operationId) | Método y ruta oficial | Caso de uso | Estado |
|------------------------------|-----------------------|-------------|--------|
| `CurrentAccountFacility/Initiate` | `POST /CurrentAccount/Initiate` | `CreateAccountUseCase` | Implementada |
| `CurrentAccountFacility/Update` | `PUT /CurrentAccount/{currentaccountid}/Update` | `PatchAccountUseCase` (solo campos presentes) | Implementada |
| `CurrentAccountFacility/Control` | `PUT /CurrentAccount/{currentaccountid}/Control` | `PatchAccountUseCase` (solo `AccountStatus`) | Implementada |
| `CurrentAccountFacility/Retrieve` | `GET /CurrentAccount/{currentaccountid}/Retrieve` | `GetAccountUseCase` | Implementada |
| BQ (`Interest/Retrieve`, `Charge/...`, ...) | — | — | No implementada |

La ruta oficial es la del YAML; `/bian/v14` es solo el prefijo de montaje (el test de contrato compara la parte oficial).
Respuesta de las 4 operaciones: `200` con el cuerpo `CurrentAccountFacility` (como define el YAML oficial, que
documenta `200`). Errores: RFC 7807 igual que el entry point REST.

## Subconjunto de campos (nombres EXACTOS del YAML)
| Campo BIAN | Dominio |
|------------|---------|
| `CurrentAccountNumber.Account` (schema `AccountIdentification`) | id de la cuenta (solo respuesta) |
| `CustomerReference.ItemInventoryType` (`ItemInventory`) | `holderName` |
| `AccountType.Currentaccounttypevalues` | `accountType` |
| `AccountCurrency` (`CurrencyCode`) | se valida ISO 4217; el dominio actual no lo persiste |
| `AccountBalance.AssetHolding` (`Balance`) | `balance` (decimal en texto; `Type=ClosingBooked`, `CreditDebitIndicator=Credit` en la respuesta) |
| `AccountStatus.Accountstatustypevalues` | `Enabled`=ACTIVE, `Disabled`=INACTIVE/FROZEN, `Deleted`=CLOSED, `Pending`/`Proforma`=INACTIVE |

El schema oficial `Balance` no define un campo de importe; por eso el saldo viaja en `AssetHolding`.

## Eventos (AsyncAPI)
`BianEventMapper`: `AccountOpened` → canal `CurrentAccountFacility/Created`, `AccountUpdated` →
`CurrentAccountFacility/Updated` (el ejemplo no publica eventos BIAN: solo el mapeo y su test).

## Generación con nombres BIAN
`python3 scripts/apply-bian-profile.py --target <copia>` aplica este mapa (lista exacta de identificadores):

| Base | BIAN |
|------|------|
| `Account` | `CurrentAccountFacility` |
| `AccountId`, `AccountData`, `AccountStatus` | `CurrentAccountFacilityId`, `...Data`, `...Status` |
| `AccountOpened` / `AccountUpdated` / `AccountDeleted` | `CurrentAccountFacilityInitiated` / `...Updated` / `...Deleted` |
| `IAccountRepository` | `ICurrentAccountFacilityRepository` |
| `CreateAccountUseCase` | `InitiateCurrentAccountFacilityUseCase` |
| `UpdateAccountUseCase` | `UpdateCurrentAccountFacilityUseCase` |
| `PatchAccountUseCase` | `ControlCurrentAccountFacilityUseCase` |
| `GetAccountUseCase` | `RetrieveCurrentAccountFacilityUseCase` |
| contexto `accounts` (subpaquetes `model/ports/usecase`) | `currentaccount` |
| paquete del agregado `account` | `currentaccountfacility` |

Limitaciones: reemplaza identificadores completos también dentro de textos (p. ej. el mensaje
`Account not found`); deja el entry point BIAN como principal (`bian.enabled=true`) y elimina el REST simple salvo
`--keep-rest`. Es idempotente (marca `.bian-profile-applied`).
