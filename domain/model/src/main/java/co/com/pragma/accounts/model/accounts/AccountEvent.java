package co.com.pragma.accounts.model.accounts;

import java.time.Instant;

/**
 * Evento del historial de una cuenta (caso tipico de acceso por clave en un
 * store key-value/wide-column como DynamoDB: PK=accountId, SK=timestamp).
 * Es la vista de mensaje de un evento de dominio: mismos campos que el
 * esquema de mensajes publicado (accountId, eventId, type, occurredAt).
 */
public record AccountEvent(String accountId, String eventId, String type, Instant occurredAt) {
}
