package com.connectedgames.match;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;

/** The AWS of the profile aws, in a container. The topic is made here, as Terraform makes it on AWS. */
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
            // createTopic gives back the topic that exists if there is one: asking twice is fine
            registry.add("match.completed.topic-arn", () -> Moto.sns(motoContainer)
                    .createTopic(r -> r.name("match-completed")).topicArn());
        };
    }
}
