package com.connectedgames.tournament.infrastructure;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;
import org.springframework.transaction.interceptor.MatchAlwaysTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

final class TransactionalUseCases {

    private TransactionalUseCases() {
    }

    static <T> T write(Class<T> useCase, T target, TransactionManager transactions) {
        return wrap(useCase, target, transactions, false);
    }

    static <T> T read(Class<T> useCase, T target, TransactionManager transactions) {
        return wrap(useCase, target, transactions, true);
    }

    private static <T> T wrap(Class<T> useCase, T target, TransactionManager transactions,
                              boolean readOnly) {
        DefaultTransactionAttribute attribute = new DefaultTransactionAttribute();
        attribute.setReadOnly(readOnly);
        MatchAlwaysTransactionAttributeSource attributes = new MatchAlwaysTransactionAttributeSource();
        attributes.setTransactionAttribute(attribute);
        ProxyFactory factory = new ProxyFactory(target);
        factory.setInterfaces(useCase);
        factory.addAdvice(new TransactionInterceptor(transactions, attributes));
        return useCase.cast(factory.getProxy());
    }
}
