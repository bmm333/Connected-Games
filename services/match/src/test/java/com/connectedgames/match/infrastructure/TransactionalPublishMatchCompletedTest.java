package com.connectedgames.match.infrastructure;

import com.connectedgames.match.application.port.in.PublishMatchCompletedUseCase;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransactionalPublishMatchCompletedTest {

    private final PublishMatchCompletedUseCase delegate = mock(PublishMatchCompletedUseCase.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final PublishMatchCompletedUseCase useCase = new TransactionalPublishMatchCompleted(delegate, transactions);

    @Test
    void theWholePassIsOneTransaction() {
        when(delegate.publishPending()).thenReturn(3);

        assertThat(useCase.publishPending()).isEqualTo(3);

        InOrder order = inOrder(transactions, delegate);
        order.verify(transactions).getTransaction(any());
        order.verify(delegate).publishPending();
        order.verify(transactions).commit(any());
    }

    @Test
    void ifTheBrokerRefusesTheTransactionIsRolledBack() {
        when(delegate.publishPending()).thenThrow(new IllegalStateException("broker down"));

        assertThatThrownBy(useCase::publishPending).isInstanceOf(IllegalStateException.class);

        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }
}
