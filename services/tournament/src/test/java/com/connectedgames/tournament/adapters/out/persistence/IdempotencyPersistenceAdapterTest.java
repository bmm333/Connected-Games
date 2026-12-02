package com.connectedgames.tournament.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.IdempotencyRecordsContract;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords.FirstCall;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, IdempotencyPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class IdempotencyPersistenceAdapterTest extends IdempotencyRecordsContract {

    @Autowired
    private IdempotencyPersistenceAdapter adapter;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactions;

    @Override
    protected IdempotencyRecords newRecords() {
        jdbc.execute("truncate table tournament.idempotency");
        return adapter;
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timeout");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theMicrosecondsOfTheCreationTimeAreKept() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0.plusNanos(123_000)), EXPIRED_BEFORE);

        Long micros = jdbc.queryForObject("select extract(microseconds from created_at)::bigint "
                + "from tournament.idempotency", Long.class);
        assertThat(micros).isEqualTo(123L);
    }

    @Test
    void theTableAcceptsOnlyOneRowPerSubjectAndKey() {
        records.claim(claim("user-1", KEY, "fp-a", new UUID(9, 1), T0), EXPIRED_BEFORE);
        records.claim(claim("user-1", KEY, "fp-b", new UUID(9, 2), T0), EXPIRED_BEFORE);

        assertThat(jdbc.queryForObject("select count(*) from tournament.idempotency", Integer.class)).isEqualTo(1);
    }

    @Test
    void manyClaimsAtTheSameTimeHaveOneWinner() throws Exception {
        int callers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int index = 0; index < callers; index++) {
            UUID resource = new UUID(9, index);
            results.add(pool.submit(() -> {
                ready.countDown();
                await(go);
                return adapter.claim(claim("user-1", KEY, "fp-a", resource, T0), EXPIRED_BEFORE);
            }));
        }
        await(ready);
        go.countDown();

        int winners = 0;
        for (Future<Boolean> result : results) {
            if (result.get(20, TimeUnit.SECONDS)) {
                winners++;
            }
        }
        pool.shutdown();

        assertThat(winners).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from tournament.idempotency", Integer.class)).isEqualTo(1);
    }

    @Test
    void aSecondClaimWaitsForTheTransactionThatHoldsTheKeyAndLosesWhenItCommits() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        Future<Boolean> first = pool.submit(() -> new TransactionTemplate(transactions).execute(status -> {
            boolean won = adapter.claim(claim("user-1", KEY, "fp-1", new UUID(9, 1), T0), EXPIRED_BEFORE);
            claimed.countDown();
            await(commit);
            return won;
        }));
        await(claimed);
        Future<Boolean> second = pool.submit(
                () -> adapter.claim(claim("user-1", KEY, "fp-2", new UUID(9, 2), T0), EXPIRED_BEFORE));

        TimeUnit.MILLISECONDS.sleep(500);
        assertThat(second.isDone()).as("the second claim waits").isFalse();
        commit.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(second.get(10, TimeUnit.SECONDS)).isFalse();
        pool.shutdown();
        assertThat(adapter.find("user-1", KEY)).contains(new FirstCall("fp-1", new UUID(9, 1)));
    }

    @Test
    void aSecondClaimWinsWhenTheTransactionThatHeldTheKeyRollsBack() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch fail = new CountDownLatch(1);
        Future<?> first = pool.submit(() -> new TransactionTemplate(transactions).execute(status -> {
            adapter.claim(claim("user-1", KEY, "fp-1", new UUID(9, 1), T0), EXPIRED_BEFORE);
            claimed.countDown();
            await(fail);
            status.setRollbackOnly();
            return null;
        }));
        await(claimed);
        Future<Boolean> second = pool.submit(
                () -> adapter.claim(claim("user-1", KEY, "fp-2", new UUID(9, 2), T0), EXPIRED_BEFORE));

        TimeUnit.MILLISECONDS.sleep(500);
        assertThat(second.isDone()).as("the second claim waits").isFalse();
        fail.countDown();

        first.get(10, TimeUnit.SECONDS);
        assertThat(second.get(10, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();
        assertThat(adapter.find("user-1", KEY)).contains(new FirstCall("fp-2", new UUID(9, 2)));
    }
}
