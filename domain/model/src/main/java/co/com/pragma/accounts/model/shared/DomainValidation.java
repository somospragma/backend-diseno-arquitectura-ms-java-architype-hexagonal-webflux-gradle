package co.com.pragma.accounts.model.shared;

import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.exception.ErrorCatalog;
import java.util.Map;

/**
 * Fabrica de errores de validacion de dominio. Usa el codigo de validacion del
 * catalogo de errores (ACC-400-001), que el entry point traduce a HTTP 400.
 */
public final class DomainValidation {

    private DomainValidation() {
    }

    public static BusinessException invalid(String field, String message) {
        return new BusinessException(
            ErrorCatalog.VALIDATION_ERROR.code(), message, Map.of("field", field));
    }

    /** Exige un texto no nulo ni en blanco y lo devuelve tal cual. */
    public static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw invalid(field, field + " must not be blank");
        }
        return value;
    }
}
