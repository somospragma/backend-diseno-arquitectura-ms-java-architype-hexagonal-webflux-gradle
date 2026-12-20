package co.com.pragma.accounts.infrastructure.iso20022;

import co.com.pragma.accounts.model.shared.DomainValidation;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URL;
import java.util.Objects;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.xml.sax.SAXException;

/**
 * Validador XSD (FIN-O-010) contra el esquema oficial de la version configurada. El XSD se
 * toma del classpath ({@code iso20022/xsd/camt.053.001.<ver>.xsd}), copiado en el build desde
 * {@code contracts/iso20022/} (versionado con sha256 en {@code contracts/iso20022/SOURCE}).
 * Con el constructor de produccion, si el recurso falta el arranque falla (fail fast).
 * Procesamiento XML seguro: sin DTD ni acceso externo. El esquema se carga una vez al
 * construir (arranque); {@link #validate(String)} es CPU: invocar desde Schedulers.boundedElastic().
 */
public class Iso20022XsdValidator {

    private final Camt053Version version;
    private final Schema schema;

    /** Usa el XSD empaquetado en el classpath; falla si no esta. */
    public Iso20022XsdValidator(Camt053Version version) {
        this(version, requireBundled(version));
    }

    /** Usa el XSD de {@code schemaUrl}; si es null, el validador queda no disponible (solo tests). */
    public Iso20022XsdValidator(Camt053Version version, URL schemaUrl) {
        this.version = Objects.requireNonNull(version, "version");
        this.schema = schemaUrl == null ? null : load(schemaUrl);
    }

    /** URL del XSD oficial empaquetado en el classpath para la version, o null si no esta. */
    public static URL bundledResource(Camt053Version version) {
        return Iso20022XsdValidator.class.getClassLoader().getResource(version.xsdResource());
    }

    public Camt053Version version() {
        return version;
    }

    /** Hay un XSD cargado y se puede validar. */
    public boolean isAvailable() {
        return schema != null;
    }

    /** Valida el documento; lanza error de validacion de dominio si no cumple el XSD. */
    public void validate(String xml) {
        if (schema == null) {
            throw new IllegalStateException("XSD oficial no presente: ver docs/profiles.md");
        }
        try {
            Validator validator = schema.newValidator();
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            validator.validate(new StreamSource(new StringReader(xml)));
        } catch (SAXException e) {
            throw DomainValidation.invalid("camt.053",
                "XML does not comply with " + version.messageId() + ": " + e.getMessage());
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the XML to validate", e);
        }
    }

    private static URL requireBundled(Camt053Version version) {
        URL url = bundledResource(Objects.requireNonNull(version, "version"));
        if (url == null) {
            throw new IllegalStateException("XSD " + version.xsdResource()
                + " not found in the classpath; check the resources of the iso20022 module (see docs/profiles.md)");
        }
        return url;
    }

    private static Schema load(URL schemaUrl) {
        try (InputStream in = schemaUrl.openStream()) {
            SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newSchema(new StreamSource(in, schemaUrl.toExternalForm()));
        } catch (SAXException | IOException e) {
            throw new IllegalStateException("Invalid XSD: " + schemaUrl, e);
        }
    }
}
