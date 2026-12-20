package co.com.pragma.accounts.infrastructure.iso20022;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.shared.DomainValidation;
import co.com.pragma.accounts.ports.accounts.IBalanceStatementGateway;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Supplier;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Adaptador anticorrupcion ISO 20022: emite el estado de saldo como camt.053 en la version
 * configurada ({@code iso20022.camt053.version}, 13 por defecto, 08) y lo valida contra el XSD
 * oficial de esa version. Todo el trabajo (JAXB, validacion XSD) es bloqueante/CPU y corre en
 * Schedulers.boundedElastic(); el event loop nunca se bloquea. El dominio solo conoce
 * {@link IBalanceStatementGateway}.
 */
public class Iso20022BalanceStatementAdapter implements IBalanceStatementGateway {

    private final Camt053Mapper mapper;
    private final Iso20022XsdValidator validator;
    private final Clock clock;
    private final Supplier<String> idGenerator;

    public Iso20022BalanceStatementAdapter(
        Camt053Mapper mapper, Iso20022XsdValidator validator, Clock clock, Supplier<String> idGenerator) {
        this.mapper = mapper;
        this.validator = validator;
        this.clock = clock;
        this.idGenerator = idGenerator;
    }

    /** Ids ISO (Max35Text): UUID sin guiones, 32 caracteres. */
    public static String newIsoId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    @Override
    public Mono<String> emit(BalanceStatement statement) {
        return Mono.fromCallable(() -> renderXml(statement)).subscribeOn(Schedulers.boundedElastic());
    }

    /** camt.053 XML -&gt; dominio (lectura/round-trip). */
    public Mono<BalanceStatement> read(String xml) {
        return Mono.fromCallable(() -> parseXml(xml)).subscribeOn(Schedulers.boundedElastic());
    }

    /** Sincrono (visible para tests y round-trip por propiedades). */
    String renderXml(BalanceStatement statement) {
        OffsetDateTime createdAt = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
        String xml = mapper.toMx(statement, idGenerator.get(), idGenerator.get(), createdAt).message();
        if (validator != null && validator.isAvailable()) {
            validator.validate(xml);
        }
        return xml;
    }

    /** Sincrono. Rechaza DTD/entidades (XXE) y documentos con el namespace de otra version. */
    BalanceStatement parseXml(String xml) {
        if (xml == null || xml.isBlank()) {
            throw DomainValidation.invalid("camt.053", "XML is required");
        }
        if (Camt053Documents.declaresDtdOrEntities(xml)) {
            throw DomainValidation.invalid("camt.053", "DTD and entities are not allowed");
        }
        if (!mapper.namespace().equals(Camt053Documents.rootNamespace(xml))) {
            throw DomainValidation.invalid("camt.053",
                "XML is not a valid " + mapper.version().messageId() + " document");
        }
        var mx = mapper.parse(xml);
        if (mx == null) {
            throw DomainValidation.invalid("camt.053",
                "XML is not a valid " + mapper.version().messageId() + " document");
        }
        return mapper.fromMx(mx);
    }
}
