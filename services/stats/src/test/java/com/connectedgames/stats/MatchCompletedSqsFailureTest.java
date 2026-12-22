package com.connectedgames.stats;

import com.connectedgames.stats.application.port.in.RecordMatchCompletedUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Profile aws, with a database that fails on purpose: the message is not lost, it ends in the dead letter queue. */
@SpringBootTest
@ActiveProfiles("aws")
@Import({TestcontainersConfiguration.class, MotoTestConfiguration.class})
class MatchCompletedSqsFailureTest {

    @MockitoBean
    RecordMatchCompletedUseCase record;
    @Autowired
    GenericContainer<?> motoContainer;

    @Test
    void aMessageThatFailsIsTriedAgainAndThenKeptInTheDeadLetterQueue() throws Exception {
        when(record.record(any())).thenThrow(new IllegalStateException("database down"));
        SqsClient sqs = Moto.sqs(motoContainer);

        Moto.send(sqs, Moto.QUEUE, Messages.completed(UUID.randomUUID()));

        long deadline = System.currentTimeMillis() + 20_000;
        while (Moto.left(sqs, Moto.DEAD_LETTERS) == 0) {
            assertThat(System.currentTimeMillis()).as("the message in the dead letter queue within 20 seconds")
                    .isLessThan(deadline);
            Thread.sleep(200);
        }
        verify(record, atLeast(Moto.TRIES)).record(any());
        assertThat(Moto.left(sqs, Moto.QUEUE)).isZero();
    }
}
