package com.connectedgames.match.infrastructure;

import com.connectedgames.match.Fixtures;
import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.adapters.out.persistence.OutboxPersistenceAdapter;
import com.connectedgames.match.application.PublishMatchCompletedService;
import com.connectedgames.match.application.port.in.PublishMatchCompletedUseCase;
import com.connectedgames.match.application.port.out.MatchCompleted;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, OutboxPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OutboxCopiesTest {

    @Autowired OutboxPersistenceAdapter outbox;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void emptyTheOutbox() {
        jdbc.update("delete from match.outbox_event");
    }

    private PublishMatchCompletedUseCase copy(MatchCompletedPublisher publisher) {
        return new TransactionalPublishMatchCompleted(
                new PublishMatchCompletedService(outbox, publisher, Clock.systemUTC()), transactions);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aCopySkipsTheMessagesAnotherCopyIsSending() throws Exception {
        MatchCompleted first = Fixtures.completed();
        MatchCompleted second = Fixtures.completed();
        outbox.add(first);
        outbox.add(second);
        List<MatchCompleted> byA = new CopyOnWriteArrayList<>();
        List<MatchCompleted> byB = new CopyOnWriteArrayList<>();
        CountDownLatch aIsSending = new CountDownLatch(1);
        CountDownLatch aMayGoOn = new CountDownLatch(1);
        PublishMatchCompletedUseCase a = copy(message -> {
            byA.add(message);
            aIsSending.countDown();
            await(aMayGoOn);
        });
        PublishMatchCompletedUseCase b = copy(byB::add);

        CompletableFuture<Integer> sentByA = CompletableFuture.supplyAsync(a::publishPending);
        await(aIsSending);
        MatchCompleted third = Fixtures.completed();
        outbox.add(third);

        int sentByB = assertTimeoutPreemptively(Duration.ofSeconds(5), b::publishPending);
        aMayGoOn.countDown();

        assertThat(sentByB).isEqualTo(1);
        assertThat(byB).containsExactly(third);
        assertThat(sentByA.get(5, TimeUnit.SECONDS)).isEqualTo(2);
        assertThat(byA).containsExactly(first, second);
    }

    @Test
    void whatACopyCouldNotSendIsSentByAnotherOne() {
        MatchCompleted first = Fixtures.completed();
        MatchCompleted second = Fixtures.completed();
        outbox.add(first);
        outbox.add(second);
        List<MatchCompleted> byA = new CopyOnWriteArrayList<>();
        PublishMatchCompletedUseCase a = copy(message -> {
            if (!byA.isEmpty()) {
                throw new IllegalStateException("broker down");
            }
            byA.add(message);
        });
        List<MatchCompleted> byB = new CopyOnWriteArrayList<>();

        assertThatThrownBy(a::publishPending).isInstanceOf(IllegalStateException.class);
        int sentByB = copy(byB::add).publishPending();

        assertThat(byA).containsExactly(first);
        assertThat(sentByB).isEqualTo(2);
        assertThat(byB).containsExactly(first, second);
    }
}
