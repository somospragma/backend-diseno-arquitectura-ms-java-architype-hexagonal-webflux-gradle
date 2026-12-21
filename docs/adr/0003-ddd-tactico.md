# ADR 0003: DDD táctico (bounded context, agregado, eventos de dominio)

## Estado
Aceptado.

## Contexto
El modelo de dominio original eran clases/records anémicos (Lombok `@Data`/`@Builder`) y los casos de uso
contenían las reglas del negocio y construían eventos a mano. El framework de madurez (ARQ-O-007, ARQ-O-009..018)
exige DDD táctico: contexto delimitado, agregado raíz rico, value objects, eventos de dominio, un repositorio por
agregado y reglas de arquitectura que lo verifiquen.

## Decisión
- **Un micro = un bounded context**: `Accounts`. El código se organiza por contexto y luego por agregado:
  `model.accounts.account` (agregado), `ports.accounts`, `usecase.accounts`. Lo compartido vive en el shared kernel
  `model.shared` (bases DDD y value objects financieros). `model.exception` y `model.sensitive` se mantienen.
- **Agregado raíz `Account`**: constructor privado, fábricas `open` (registra `AccountOpened`) y `restore`
  (rehidrata sin eventos); métodos de negocio `replace`, `apply` (patch) y `delete`, que validan invariantes antes de
  mutar y registran `AccountUpdated`/`AccountDeleted`. Sin setters públicos, sin Lombok, sin Spring/R2DBC.
  Es síncrono y puro: el flujo reactivo vive en los casos de uso.
- **Value objects** inmutables y autovalidados: `AccountId`, `EmailAddress`, `Money`, `AccountStatus`; y en el shared
  kernel `CurrencyCode`, `MonetaryAmount`, `Iban`, `Bic`.
- **Eventos de dominio vía puerto**: los casos de uso guardan el agregado y, solo si el guardado tuvo éxito, entregan
  `aggregate.pullEvents()` a `IDomainEventPublisher`. El tipo estable de cada evento mapea a los códigos de mensaje
  existentes (`ACCOUNT_CREATED|UPDATED|DELETED`) y el esquema publicado no cambia; el mapeo evento → mensaje vive en
  infraestructura (`CompositeDomainEventPublisher`). **Brecha MSG-BP-005**: el arquetipo no tiene outbox
  transaccional; la publicación ocurre después de guardar y un fallo de publicación se propaga al llamador (la cuenta
  ya está persistida). Introducir un outbox es una evolución futura.
- **Repositorio por agregado**: `IAccountRepository` (antes `IAccountGateway`) recibe y devuelve `Account`/`AccountId`;
  la búsqueda por criterios devuelve raíces.
- **El id lo genera el dominio** (`AccountId.generate()`): el adaptador R2DBC distingue INSERT de UPDATE con
  `existsById` + `R2dbcEntityTemplate.insert`.
- **Tests de arquitectura** (`DddArchitectureTest`): dominio sin framework, value objects inmutables, raíces sin setters
  y sin referencias a otras raíces, repositorios solo con raíces/VO/criterios, contextos independientes y entidades
  internas encapsuladas. Los value objects y el agregado además tienen tests de propiedades (jqwik).

## Excepción Flat (ARQ-O-018)
Un CRUD simple (menos de 3 endpoints) puede usar la arquitectura plana Controller → Service → Repository sin agregado.
Este arquetipo NO la usa: tiene lógica de negocio (estados, saldo, eventos) que justifica el agregado.

## BIAN
El ejemplo base **no usa nombres BIAN**: usa los del glosario (`Account`). El perfil BIAN v14 es opcional
(`docs/bian.md`, `docs/profiles.md`) y `scripts/apply-bian-profile.py` renombra el dominio a los nombres BIAN.

## Consecuencias
- (+) Invariantes en un solo lugar y testeables sin framework; eventos coherentes con el estado guardado.
- (+) Fronteras verificadas automáticamente.
- (−) PUT ya no borra el estado de la cuenta (antes lo dejaba nulo): si el reemplazo no informa estado, se conserva.
- (−) Sin outbox: ver brecha MSG-BP-005.
