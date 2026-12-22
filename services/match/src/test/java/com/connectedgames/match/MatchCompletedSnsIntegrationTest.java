package com.connectedgames.match;

import com.connectedgames.match.adapters.out.json.MatchCompletedJson;
import com.connectedgames.match.adapters.out.sns.SnsMatchCompletedPublisher;
import com.connectedgames.match.application.port.out.MatchCompleted;
import com.connectedgames.match.application.port.out.MatchCompletedOutbox;
import com.connectedgames.match.application.port.out.MatchCompletedPublisher;
import com.connectedgames.match.domain.MatchId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Profile aws: the outbox sends MatchCompleted to SNS, and every queue behind the topic gets it. */
@Import({TestcontainersConfiguration.class, MosquittoTestConfiguration.class, MotoTestConfiguration.class})
@SpringBootTest
@ActiveProfiles("aws")
class MatchCompletedSnsIntegrationTest {

    @Autowired
    MatchCompletedPublisher publisher;
    @Autowired
    MatchCompletedOutbox outbox;
    @Autowired
    PlatformTransactionManager transactions;
    @Autowired
    GenericContainer<?> motoContainer;
    @Value("${match.completed.topic-arn}")
    String topic;

    @Test
    void onAwsMatchCompletedGoesToSnsAndNotToTheBroker() {
        assertThat(publisher).isInstanceOf(SnsMatchCompletedPublisher.class);
    }

    @Test
    void aMessageOfTheOutboxReachesTheQueuesOfStatsAndTournament() {
        SnsClient sns = Moto.sns(motoContainer);
        SqsClient sqs = Moto.sqs(motoContainer);
        String stats = Moto.queueOn(sns, sqs, topic, "stats-" + UUID.randomUUID());
        String tournament = Moto.queueOn(sns, sqs, topic, "tournament-" + UUID.randomUUID());
        MatchCompleted message = Fixtures.completed(new MatchId(UUID.randomUUID()));

        // As when a match is closed: the message is written, the schedule of the outbox sends it
        new TransactionTemplate(transactions).executeWithoutResult(t -> outbox.add(message));

        assertThat(next(sqs, stats)).isEqualTo(MatchCompletedJson.write(message));
        assertThat(next(sqs, tournament)).isEqualTo(MatchCompletedJson.write(message));
    }

    private static String next(SqsClient sqs, String queue) {
        List<Message> received = sqs.receiveMessage(r -> r.queueUrl(queue).waitTimeSeconds(10)).messages();
        assertThat(received).as("a message in " + queue + " within 10 seconds").hasSize(1);
        return received.get(0).body();
    }
}
