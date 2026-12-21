package co.com.pragma.accounts.model.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.com.pragma.accounts.model.exception.BusinessException;
import co.com.pragma.accounts.model.exception.ErrorCatalog;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DddBasesTest {

    record TestEvent(String eventId, Instant occurredAt, String aggregateId) implements DomainEvent {
        @Override
        public String type() {
            return "TEST";
        }

        @Override
        public int schemaVersion() {
            return 1;
        }
    }

    static final class Sample extends AggregateRoot<String> {
        Sample(String id) {
            super(id);
        }

        void touch(String eventId) {
            registerEvent(new TestEvent(eventId, Instant.EPOCH, getId()));
        }

        void touchNull() {
            registerEvent(null);
        }
    }

    static final class Other extends Entity<String> {
        Other(String id) {
            super(id);
        }
    }

    @Test
    void entityRequiresId() {
        assertThrows(NullPointerException.class, () -> new Other(null));
    }

    @Test
    void entitiesAreEqualByTypeAndIdentity() {
        Other a = new Other("1");
        assertEquals(a, a);
        assertEquals(new Other("1"), a);
        assertEquals(new Other("1").hashCode(), a.hashCode());
        assertNotEquals(new Other("2"), a);
        assertNotEquals(null, a);
        assertNotEquals("1", a);
        // mismo id pero distinto tipo: no son iguales
        assertNotEquals(new Sample("1"), a);
    }

    @Test
    void aggregateRootAccumulatesAndClearsEventsWhenPulled() {
        Sample sample = new Sample("1");
        assertTrue(sample.pullEvents().isEmpty());

        sample.touch("e-1");
        sample.touch("e-2");
        List<DomainEvent> pulled = sample.pullEvents();

        assertEquals(2, pulled.size());
        assertEquals("e-1", pulled.get(0).eventId());
        assertEquals("e-2", pulled.get(1).eventId());
        assertTrue(sample.pullEvents().isEmpty(), "pullEvents limpia la lista");
    }

    @Test
    void pulledEventsAreAnImmutableCopy() {
        Sample sample = new Sample("1");
        sample.touch("e-1");

        List<DomainEvent> pulled = sample.pullEvents();

        assertThrows(UnsupportedOperationException.class, () -> pulled.add(new TestEvent("x", Instant.EPOCH, "1")));
    }

    @Test
    void registeringNullEventFails() {
        Sample sample = new Sample("1");
        assertThrows(NullPointerException.class, sample::touchNull);
    }

    @Test
    void domainValidationBuildsBusinessErrorWithCatalogCode() {
        BusinessException error = DomainValidation.invalid("email", "bad");

        assertEquals(ErrorCatalog.VALIDATION_ERROR.code(), error.code());
        assertEquals("bad", error.getMessage());
        assertEquals("email", error.metadata().get("field"));
    }

    @Test
    void requireTextReturnsSameValueOrFails() {
        String value = "text";
        assertSame(value, DomainValidation.requireText(value, "f"));
        assertThrows(BusinessException.class, () -> DomainValidation.requireText(null, "f"));
        assertThrows(BusinessException.class, () -> DomainValidation.requireText("  ", "f"));
        assertFalse(assertThrows(BusinessException.class, () -> DomainValidation.requireText("", "name"))
            .getMessage().isBlank());
    }
}
