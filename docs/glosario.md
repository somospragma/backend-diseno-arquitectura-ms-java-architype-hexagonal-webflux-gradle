# Glosario de Dominio (Lenguaje Ubicuo)

Vocabulario compartido entre negocio y código (NOM-O-008). Los nombres del código reflejan este glosario.

| Término | Definición |
|---------|------------|
| Account | Cuenta de un titular. Tiene tipo, saldo, estado y datos de contacto (email es PII). |
| Account Type | Clasificación de la cuenta (SAVINGS, CHECKING). |
| Account Status | Estado del ciclo de vida (ACTIVE, ...). |
| Credit Score | Puntaje crediticio consultado a un proveedor externo. |
| Account Event | Hecho ocurrido sobre una cuenta (creada, actualizada), almacenado en el historial. |
| Gateway | Puerto de salida del dominio hacia un sistema externo (nombre de dominio, nunca del sistema). |
| Use Case | Operación de negocio orquestada por la capa de aplicación, libre de framework. |
| Bounded context Accounts | Contexto delimitado de este microservicio (un micro = un contexto). Paquetes `model.accounts`, `ports.accounts`, `usecase.accounts`. |
| AggregateRoot | Raíz de agregado (`Account`): único punto de entrada para modificar el agregado; acumula eventos de dominio y expone `pullEvents()`. |
| Domain event | Hecho de negocio ya ocurrido (`AccountOpened` = `ACCOUNT_CREATED`, `AccountUpdated` = `ACCOUNT_UPDATED`, `AccountDeleted` = `ACCOUNT_DELETED`). |
| Repository | Puerto de persistencia de UN agregado (`IAccountRepository`): recibe y devuelve raíces e ids. |
| Shared kernel | Paquete `model.shared`: bases DDD (`AggregateRoot`, `Entity`, `DomainEvent`, `ValueObject`) y value objects financieros compartidos. |
| CurrencyCode | Value object de moneda ISO 4217 (3 letras, lista cerrada de la plataforma). |
| MonetaryAmount | Value object importe + `CurrencyCode`; escala máxima por moneda (minor units ISO 4217). |
| Iban | Value object IBAN (ISO 13616): normalizado, 15-34 caracteres, módulo 97. |
| Bic | Value object BIC/SWIFT (ISO 9362): 8 u 11 caracteres. |
| BalanceStatement | Value object del perfil ISO 20022: saldo de una cuenta (IBAN + `MonetaryAmount` + fecha) que se emite como camt.053.001.13 (por defecto) o camt.053.001.08 (`iso20022.camt053.version`). |
