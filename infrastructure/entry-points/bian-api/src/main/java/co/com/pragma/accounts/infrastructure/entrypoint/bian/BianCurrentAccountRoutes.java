package co.com.pragma.accounts.infrastructure.entrypoint.bian;

import java.util.List;

/**
 * Catalogo de rutas BIAN v14 que expone este modulo: SOLO las 4 operaciones del
 * Control Record {@code CurrentAccountFacility} del Service Domain {@code CurrentAccount}.
 * Las rutas oficiales se montan bajo {@link #MOUNT_PREFIX}; el test de contrato
 * compara la parte oficial (sin el prefijo de montaje) con el YAML fijado.
 */
public final class BianCurrentAccountRoutes {

    /** Prefijo de montaje: la ruta oficial es p. ej. {@code /bian/v14/CurrentAccount/Initiate}. */
    public static final String MOUNT_PREFIX = "/bian/v14";

    /** Nombre de la variable de ruta oficial del YAML. */
    public static final String ID_VARIABLE = "currentaccountid";

    /** Ruta oficial (sin prefijo), metodo HTTP y operationId del YAML. */
    public record Route(String method, String path, String operationId) {
    }

    public static final Route INITIATE =
        new Route("POST", "/CurrentAccount/Initiate", "CurrentAccountFacility/Initiate");
    public static final Route UPDATE =
        new Route("PUT", "/CurrentAccount/{currentaccountid}/Update", "CurrentAccountFacility/Update");
    public static final Route CONTROL =
        new Route("PUT", "/CurrentAccount/{currentaccountid}/Control", "CurrentAccountFacility/Control");
    public static final Route RETRIEVE =
        new Route("GET", "/CurrentAccount/{currentaccountid}/Retrieve", "CurrentAccountFacility/Retrieve");

    public static final List<Route> ALL = List.of(INITIATE, UPDATE, CONTROL, RETRIEVE);

    private BianCurrentAccountRoutes() {
    }
}
