package com.connectedgames.tournament;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;

@TestConfiguration(proxyBeanMethods = false)
public class MotoTestConfiguration {

    @Bean
    public GenericContainer<?> motoContainer() {
        return Moto.container();
    }

    @Bean
    public DynamicPropertyRegistrar awsProperties(GenericContainer<?> motoContainer) {
        return registry -> {
            registry.add("spring.cloud.aws.endpoint", () -> Moto.endpoint(motoContainer).toString());
            registry.add("spring.cloud.aws.region.static", () -> Moto.REGION);
            registry.add("spring.cloud.aws.credentials.access-key", () -> Moto.KEY);
            registry.add("spring.cloud.aws.credentials.secret-key", () -> Moto.KEY);
            registry.add("tournament.completed.queue", () -> Moto.queueWithDeadLetters(Moto.sqs(motoContainer)));
        };
    }
}
