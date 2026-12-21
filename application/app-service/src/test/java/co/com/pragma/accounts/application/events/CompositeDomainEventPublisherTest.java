package co.com.pragma.accounts.application.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import co.com.pragma.accounts.model.accounts.AccountEvent;
import co.com.pragma.accounts.model.accounts.account.event.AccountDeleted;
import co.com.pragma.accounts.model.accounts.account.event.AccountOpened;
import co.com.pragma.accounts.model.shared.DomainEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CompositeDomainEventPublisherTest {

    private static final Instant NOW = Instant.parse("2026-03-01T10:15:30Z");

    @Test
    void shouldMapDomainEventsToMessagesAndDeliverToEveryOutputInOrder() {
        List<String> delivered = new ArrayList<>();
        Function<AccountEvent, Mono<Void>> first = e -> Mono.fromRunnable(() -> delivered.add("A:" + e.type()));
        Function<AccountEvent, Mono<Void>> second = e -> Mono.fromRunnable(() -> delivered.add("B:" + e.type()));
        CompositeDomainEventPublisher publisher = new CompositeDomainEventPublisher(List.of(first, second));
        AccountOpened opened = AccountOpened.of("acc-1", NOW);
        AccountDeleted deleted = AccountDeleted.of("acc-1", NOW);

        StepVerifier.create(publisher.publishAll(List.of(opened, deleted))).verifyComplete();

        assertEquals(
            List.of("A:ACCOUNT_CREATED", "B:ACCOUNT_CREATED", "A:ACCOUNT_DELETED", "B:ACCOUNT_DELETED"), delivered);
    }

    @Test
    void shouldKeepTheMessageSchemaOfThePublishedEvents() {
        AccountOpened opened = AccountOpened.of("acc-1", NOW);

        AccountEvent message = CompositeDomainEventPublisher.toMessage(opened);

        assertEquals("acc-1", message.accountId());
        assertEquals(opened.eventId(), message.eventId());
        assertEquals("ACCOUNT_CREATED", message.type());
        assertEquals(NOW, message.occurredAt());
    }

    @Test
    void shouldDoNothingWithoutOutputsOrEvents() {
        List<DomainEvent> events = List.of(AccountOpened.of("acc-1", NOW));
        List<String> delivered = new ArrayList<>();
        Function<AccountEvent, Mono<Void>> output = e -> Mono.fromRunnable(() -> delivered.add(e.type()));

        StepVerifier.create(new CompositeDomainEventPublisher(List.of()).publishAll(events)).verifyComplete();
        StepVerifier.create(new CompositeDomainEventPublisher(List.of(output)).publishAll(List.of())).verifyComplete();

        assertEquals(List.of(), delivered);
    }

    @Test
    void shouldPropagateOutputFailures() {
        Function<AccountEvent, Mono<Void>> failing = e -> Mono.error(new IllegalStateException("broker down"));
        CompositeDomainEventPublisher publisher = new CompositeDomainEventPublisher(List.of(failing));

        StepVerifier.create(publisher.publishAll(List.of(AccountOpened.of("acc-1", NOW))))
            .expectError(IllegalStateException.class)
            .verify();
    }
}
