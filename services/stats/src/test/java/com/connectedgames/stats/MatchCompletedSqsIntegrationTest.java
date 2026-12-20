package com.connectedgames.stats;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Profile aws, the whole way: a message in the queue of stats, the service, the database. No broker at all. */
@SpringBootTest
@ActiveProfiles("aws")
@Import({TestcontainersConfiguration.class, MotoTestConfiguration.class})
class MatchCompletedSqsIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ApplicationContext context;
    @Autowired
    GenericContainer<?> motoContainer;

    private SqsClient sqs;

    @BeforeEach
    void connect() {
        sqs = Moto.sqs(motoContainer);
    }

    private void send(String body) {
        Moto.send(sqs, Moto.QUEUE, body);
    }

    private boolean isSaved(UUID match) {
        return jdbc.queryForObject("select count(*) from match_result where match_id = ?", Integer.class, match) > 0;
    }

    private void awaitSaved(UUID match) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (!isSaved(match)) {
            assertThat(System.currentTimeMillis()).as("match " + match + " saved within 10 seconds").isLessThan(deadline);
            Thread.sleep(100);
        }
    }

    /** The deletes are sent in groups, about once a second: wait for them. */
    private void awaitEmpty(String queue) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000;
        while (Moto.left(sqs, queue) > 0) {
            assertThat(System.currentTimeMillis()).as(queue + " empty within 10 seconds").isLessThan(deadline);
            Thread.sleep(200);
        }
    }

    private int rows(String table, UUID match) {
        return jdbc.queryForObject("select count(*) from " + table + " where match_id = ?", Integer.class, match);
    }

    @Test
    void onAwsStatsDoesNotConnectToTheBroker() {
        assertThat(context.getBeansOfType(MqttPahoMessageDrivenChannelAdapter.class)).isEmpty();
    }

    @Test
    void aClosedMatchInTheQueueEndsUpInTheDatabaseAndLeavesTheQueue() throws Exception {
        UUID match = UUID.randomUUID();

        send(Messages.completed(match));
        awaitSaved(match);

        assertThat(rows("match_side_result", match)).isEqualTo(2);
        assertThat(rows("scored_point", match)).isEqualTo(3);
        awaitEmpty(Moto.QUEUE);
    }

    @Test
    void theSameMessageTwiceIsSavedOnce() throws Exception {
        UUID match = UUID.randomUUID();
        UUID sentinel = UUID.randomUUID();

        // Up to 5 messages are handled at the same time: the two copies of the message may race
        send(Messages.completed(match));
        send(Messages.completed(match));
        send(Messages.completed(sentinel));
        awaitSaved(sentinel);
        awaitEmpty(Moto.QUEUE);

        assertThat(rows("match_result", match)).isEqualTo(1);
        assertThat(rows("scored_point", match)).isEqualTo(3);
    }

    @Test
    void aMessageNobodyCanReadIsKeptInTheDeadLetterQueueAndDoesNotStopTheNextOnes() throws Exception {
        UUID match = UUID.randomUUID();
        // What arrives if Terraform forgets raw delivery: the JSON of the match inside the envelope of SNS
        String envelope = "{\"Type\":\"Notification\",\"TopicArn\":\"arn:aws:sns:eu-central-1:123456789012:match-completed\","
                + "\"Message\":" + JSON.writeValueAsString(Messages.completed(UUID.randomUUID())) + "}";

        send("not json");
        send(envelope);
        send(Messages.draw(match));
        awaitSaved(match);

        long deadline = System.currentTimeMillis() + 20_000;
        while (Moto.left(sqs, Moto.DEAD_LETTERS) < 2) {
            assertThat(System.currentTimeMillis()).as("both in the dead letter queue within 20 seconds").isLessThan(deadline);
            Thread.sleep(200);
        }
        awaitEmpty(Moto.QUEUE);
    }
}
