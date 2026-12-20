package co.com.pragma.accounts.model.accounts;

/**
 * Resultado de una consulta a un servicio externo de score crediticio.
 * Modelo de dominio: no expone tipos de transporte del adapter. Referencia a
 * la cuenta solo por id.
 */
public record CreditScore(String accountId, int score, String band) {
}
