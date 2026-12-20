package co.com.pragma.accounts.infrastructure.iso20022;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.accounts.BalanceStatement;
import co.com.pragma.accounts.model.shared.Iban;
import co.com.pragma.accounts.model.shared.MonetaryAmount;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import reactor.test.StepVerifier;

/** Arranque del perfil: la version sale de iso20022.camt053.version y una invalida impide arrancar. */
class Iso20022ConfigTest {

    @Configuration
    static class ClockConfig {
        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    private static AnnotationConfigApplicationContext start(Map<String, Object> properties) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", properties));
        context.register(ClockConfig.class, Iso20022Config.class);
        context.refresh();
        return context;
    }

    private static BalanceStatement statement() {
        return new BalanceStatement(Iban.of("GB82WEST12345698765432"),
            MonetaryAmount.of(new BigDecimal("10.50"), "GBP"), LocalDate.of(2026, 1, 31));
    }

    @Test
    void shouldStayInertUnlessEnabled() {
        try (AnnotationConfigApplicationContext context = start(Map.of())) {
            assertEquals(0, context.getBeanNamesForType(Iso20022BalanceStatementAdapter.class).length);
        }
    }

    @Test
    void shouldEmitCamt053Version13ByDefault() {
        try (AnnotationConfigApplicationContext context = start(Map.of("iso20022.enabled", "true"))) {
            assertEquals(Camt053Version.V13, context.getBean(Camt053Mapper.class).version());
            assertEquals(Camt053Version.V13, context.getBean(Iso20022XsdValidator.class).version());
            StepVerifier.create(context.getBean(Iso20022BalanceStatementAdapter.class).emit(statement()))
                .assertNext(xml -> assertTrue(xml.contains(Camt053Version.V13.namespace()), xml))
                .verifyComplete();
        }
    }

    @Test
    void shouldEmitCamt053Version08WhenConfigured() {
        try (AnnotationConfigApplicationContext context = start(
            Map.of("iso20022.enabled", "true", "iso20022.camt053.version", "08"))) {
            assertEquals(Camt053Version.V08, context.getBean(Camt053Mapper.class).version());
            assertEquals(Camt053Version.V08, context.getBean(Iso20022XsdValidator.class).version());
        }
    }

    @Test
    void shouldNotStartWithAnUnsupportedVersion() {
        assertThrows(RuntimeException.class,
            () -> start(Map.of("iso20022.enabled", "true", "iso20022.camt053.version", "12")).close());
    }
}
