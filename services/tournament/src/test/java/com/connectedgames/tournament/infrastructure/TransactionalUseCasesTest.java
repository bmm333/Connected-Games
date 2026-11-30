package com.connectedgames.tournament.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

class TransactionalUseCasesTest {

    interface Counter {

        int next();

        void fail();

        void crash();
    }

    private static final class RecordingTransactions implements PlatformTransactionManager {

        final List<String> events = new ArrayList<>();
        final List<TransactionDefinition> definitions = new ArrayList<>();

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            definitions.add(definition);
            events.add("begin");
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            events.add("commit");
        }

        @Override
        public void rollback(TransactionStatus status) {
            events.add("rollback");
        }
    }

    private static final class RealCounter implements Counter {

        private final List<String> events;
        private int value;

        RealCounter(List<String> events) {
            this.events = events;
        }

        @Override
        public int next() {
            events.add("call");
            return ++value;
        }

        @Override
        public void fail() {
            events.add("call");
            throw new IllegalStateException("no");
        }

        @Override
        public void crash() {
            events.add("call");
            throw new AssertionError("broken");
        }
    }

    private final RecordingTransactions transactions = new RecordingTransactions();
    private final Counter target = new RealCounter(transactions.events);

    @Test
    void aWriteRunsInsideATransactionAndCommits() {
        Counter counter = TransactionalUseCases.write(Counter.class, target, transactions);

        assertThat(counter.next()).isEqualTo(1);

        assertThat(transactions.events).containsExactly("begin", "call", "commit");
        assertThat(transactions.definitions.get(0).isReadOnly()).isFalse();
    }

    @Test
    void aReadRunsInsideAReadOnlyTransaction() {
        Counter counter = TransactionalUseCases.read(Counter.class, target, transactions);

        counter.next();

        assertThat(transactions.events).containsExactly("begin", "call", "commit");
        assertThat(transactions.definitions.get(0).isReadOnly()).isTrue();
    }

    @Test
    void everyCallHasItsOwnTransaction() {
        Counter counter = TransactionalUseCases.write(Counter.class, target, transactions);

        assertThat(counter.next()).isEqualTo(1);
        assertThat(counter.next()).isEqualTo(2);

        assertThat(transactions.events).containsExactly("begin", "call", "commit", "begin", "call", "commit");
    }

    @Test
    void anExceptionRollsBackAndIsNotWrapped() {
        Counter counter = TransactionalUseCases.write(Counter.class, target, transactions);

        assertThatThrownBy(counter::fail).isExactlyInstanceOf(IllegalStateException.class).hasMessage("no");

        assertThat(transactions.events).containsExactly("begin", "call", "rollback");
    }

    @Test
    void anErrorRollsBackToo() {
        Counter counter = TransactionalUseCases.write(Counter.class, target, transactions);

        assertThatThrownBy(counter::crash).isExactlyInstanceOf(AssertionError.class);

        assertThat(transactions.events).containsExactly("begin", "call", "rollback");
    }

    @Test
    void aReadRollsBackWhenItFails() {
        Counter counter = TransactionalUseCases.read(Counter.class, target, transactions);

        assertThatThrownBy(counter::fail).isInstanceOf(IllegalStateException.class);

        assertThat(transactions.events).containsExactly("begin", "call", "rollback");
    }

    @Test
    void theProxyIsTheUseCaseAndNotTheImplementation() {
        Counter counter = TransactionalUseCases.write(Counter.class, target, transactions);

        assertThat(counter).isNotSameAs(target).isNotInstanceOf(RealCounter.class);
    }
}
