package com.connectedgames.tournament.infrastructure;

import com.connectedgames.tournament.adapters.in.mqtt.MatchCompletedListener;
import io.awspring.cloud.sqs.listener.QueueNotFoundStrategy;
import io.awspring.cloud.sqs.listener.SqsMessageListenerContainer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;

@Configuration
@Profile("aws")
class SqsConfiguration {

    private static final int AT_ONCE = 5;

    @Bean
    SqsMessageListenerContainer<String> matchCompletedQueue(SqsAsyncClient sqs, MatchCompletedListener listener,
                                                            @Value("${tournament.completed.queue}") String queue) {
        return SqsMessageListenerContainer.<String>builder()
                .sqsAsyncClient(sqs)
                .queueNames(queue)
                .configure(options -> options.maxConcurrentMessages(AT_ONCE).maxMessagesPerPoll(AT_ONCE)
                        // Terraform makes the queue with its dead letter queue: one made here would have none
                        .queueNotFoundStrategy(QueueNotFoundStrategy.FAIL))
                .messageListener(message -> listener.onQueueMessage(message.getPayload()))
                .build();
    }
}
