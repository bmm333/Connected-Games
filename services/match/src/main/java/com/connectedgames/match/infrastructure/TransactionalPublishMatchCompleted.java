package com.connectedgames.match.infrastructure;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.connectedgames.match.application.port.in.PublishMatchCompletedUseCase;

/**
 * One pass of the publisher in one transaction: the rows locked by the query stay locked while their messages are
 * sent, and the commit releases them together with their marks. If the broker refuses, the rollback frees the rows
 * and the next pass, of any copy, sends them again: at least once, as ADR011 says.
 */
public class TransactionalPublishMatchCompleted implements PublishMatchCompletedUseCase {

    private final PublishMatchCompletedUseCase delegate;
    private final TransactionTemplate transaction;

    TransactionalPublishMatchCompleted(PublishMatchCompletedUseCase delegate, PlatformTransactionManager transactionManager) {
        this.delegate = delegate;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public int publishPending() {
        return transaction.execute(status -> delegate.publishPending());
    }
}
