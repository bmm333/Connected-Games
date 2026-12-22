package com.connectedgames.stats.infrastructure;

import com.connectedgames.stats.adapters.in.mqtt.MatchCompletedListener;
import io.awspring.cloud.sqs.listener.QueueNotFoundStrategy;
import io.awspring.cloud.sqs.listener.SqsMessageListenerContainer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;

/**
 * Only in the cloud: MatchCompleted comes from the queue of stats, behind the SNS topic.
 * The queue keeps the messages while stats is down, and every copy of stats takes different ones.
 */
@Configuration
@Profile("aws")
class SqsConfiguration {

    // Not more messages at once than connections to the database (hikari maximum-pool-size)
    private static final int AT_ONCE = 5;

    @Bean
    SqsMessageListenerContainer<String> matchCompletedQueue(SqsAsyncClient sqs, MatchCompletedListener listener,
                                                            @Value("${stats.completed.queue}") String queue) {
        return SqsMessageListenerContainer.<String>builder()
                .sqsAsyncClient(sqs)
                .queueNames(queue)
                .configure(options -> options.maxConcurrentMessages(AT_ONCE).maxMessagesPerPoll(AT_ONCE)
                        // Terraform makes the queue with its dead letter queue: one made here would have none
                        .queueNotFoundStrategy(QueueNotFoundStrategy.FAIL))
                // The message is deleted only when onQueueMessage returns. If it throws (database down, unreadable), it comes
                // back after the visibility timeout; after 5 tries SQS moves it to the dead letter queue.
                .messageListener(message -> listener.onQueueMessage(message.getPayload()))
                .build();
    }
}
