package com.connectedgames.match.adapters.out.sns;

import com.connectedgames.match.Fixtures;
import com.connectedgames.match.Moto;
import com.connectedgames.match.adapters.out.json.MatchCompletedJson;
import com.connectedgames.match.application.port.out.MatchCompleted;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.SnsException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class SnsMatchCompletedPublisherTest {

    @Container
    static final GenericContainer<?> moto = Moto.container();

    @Test
    void theQueuesBehindTheTopicGetTheSameJsonAsTheBroker() {
        SnsClient sns = Moto.sns(moto);
        SqsClient sqs = Moto.sqs(moto);
        String topic = sns.createTopic(r -> r.name("completed-" + UUID.randomUUID())).topicArn();
        String queue = Moto.queueOn(sns, sqs, topic, "stats-" + UUID.randomUUID());
        MatchCompleted message = Fixtures.completed();

        new SnsMatchCompletedPublisher(sns, topic).publish(message);

        List<Message> received = sqs.receiveMessage(r -> r.queueUrl(queue).waitTimeSeconds(5)).messages();
        assertThat(received).hasSize(1);
        assertThat(received.get(0).body()).isEqualTo(MatchCompletedJson.write(message));
    }

    @Test
    void ifSnsRefusesTheErrorGoesUpSoTheMessageStaysInTheOutbox() {
        String missing = "arn:aws:sns:" + Moto.REGION + ":123456789012:no-such-topic";

        assertThatThrownBy(() -> new SnsMatchCompletedPublisher(Moto.sns(moto), missing).publish(Fixtures.completed()))
                .isInstanceOf(SnsException.class);
    }
}
