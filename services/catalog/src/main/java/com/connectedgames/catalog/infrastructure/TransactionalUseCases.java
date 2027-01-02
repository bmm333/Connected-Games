package com.connectedgames.catalog.infrastructure;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.interceptor.DefaultTransactionAttribute;
import org.springframework.transaction.interceptor.MatchAlwaysTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

final class TransactionalUseCases {

    private TransactionalUseCases() {
    }

    static <T> T write(Class<T> useCase, T target, TransactionManager transactions) {
        MatchAlwaysTransactionAttributeSource attributes = new MatchAlwaysTransactionAttributeSource();
        attributes.setTransactionAttribute(new DefaultTransactionAttribute());
        ProxyFactory factory = new ProxyFactory(target);
        factory.setInterfaces(useCase);
        factory.addAdvice(new TransactionInterceptor(transactions, attributes));
        return useCase.cast(factory.getProxy());
    }
}
