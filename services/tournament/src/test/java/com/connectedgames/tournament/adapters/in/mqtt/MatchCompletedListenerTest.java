package com.connectedgames.tournament.adapters.in.mqtt;

import static com.connectedgames.tournament.adapters.in.mqtt.Messages.MATCH;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.expected;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.json;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.message;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.MatchCompletedResult;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.RejectionReason;

class MatchCompletedListenerTest {

    private static final TournamentId TOURNAMENT = new TournamentId(new UUID(4, 4));

    private final Logger logger = (Logger) LoggerFactory.getLogger(MatchCompletedListener.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final List<CompletedMatch> applied = new ArrayList<>();
    private Level previous;

    @BeforeEach
    void captureLogs() {
        previous = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logs);
        logger.setLevel(previous);
    }

    private MatchCompletedListener listener(MatchCompletedResult result) {
        return new MatchCompletedListener(event -> {
            applied.add(event);
            return result;
        });
    }

    @Test
    void givesTheMatchToTheUseCase() {
        listener(new MatchCompletedResult.Applied(TOURNAMENT)).onMessage(json(message()));

        assertThat(applied).containsExactly(expected());
    }

    @Test
    void dropsWhatItCannotReadAndSaysSo() {
        listener(new MatchCompletedResult.Applied(TOURNAMENT)).onMessage("not json");

        assertThat(applied).isEmpty();
        assertThat(logs.list).singleElement().satisfies(entry -> {
            assertThat(entry.getLevel()).isEqualTo(Level.WARN);
            assertThat(entry.getFormattedMessage()).startsWith("MatchCompleted dropped: Not a valid MatchCompleted");
        });
    }

    static Stream<Arguments> results() {
        return Stream.of(
                Arguments.of(new MatchCompletedResult.Applied(TOURNAMENT), Level.INFO,
                        "Match " + MATCH + " recorded in tournament " + TOURNAMENT.value()),
                Arguments.of(new MatchCompletedResult.Unchanged(TOURNAMENT), Level.DEBUG,
                        "Match " + MATCH + " was already recorded in tournament " + TOURNAMENT.value()),
                Arguments.of(new MatchCompletedResult.Rejected(TOURNAMENT, RejectionReason.OTHER_TABLE), Level.WARN,
                        "Match " + MATCH + " kept as a rejected result of tournament " + TOURNAMENT.value()
                                + ": OTHER_TABLE"),
                Arguments.of(new MatchCompletedResult.Ignored("friendly"), Level.DEBUG,
                        "Match " + MATCH + " ignored: friendly"),
                Arguments.of(new MatchCompletedResult.Discarded("wrong players"), Level.WARN,
                        "Match " + MATCH + " discarded: wrong players"));
    }

    @ParameterizedTest
    @MethodSource("results")
    void logsWhatHappened(MatchCompletedResult result, Level level, String text) {
        listener(result).onMessage(json(message()));

        assertThat(logs.list).singleElement().satisfies(entry -> {
            assertThat(entry.getLevel()).isEqualTo(level);
            assertThat(entry.getFormattedMessage()).isEqualTo(text);
        });
    }

    @Test
    void aRejectedResultIsHandledSoTheMessageIsNotSentAgain() {
        MatchCompletedListener listener =
                listener(new MatchCompletedResult.Rejected(TOURNAMENT, RejectionReason.NOT_ON_A_TABLE));

        assertThatCode(() -> listener.onQueueMessage(json(message()))).doesNotThrowAnyException();

        assertThat(applied).containsExactly(expected());
        assertThat(logs.list).singleElement().satisfies(entry -> {
            assertThat(entry.getLevel()).isEqualTo(Level.WARN);
            assertThat(entry.getFormattedMessage()).endsWith(": NOT_ON_A_TABLE");
        });
    }

    @Test
    void aFailureReachesTheClientSoTheBrokerSendsTheMessageAgain() {
        MatchCompletedListener failing = new MatchCompletedListener(event -> {
            throw new IllegalStateException("database is down");
        });

        assertThatThrownBy(() -> failing.onMessage(json(message()))).hasMessage("database is down");
    }

    @Test
    void fromAQueueAMessageNobodyCanReadGoesUpSoItEndsInTheDeadLetterQueue() {
        assertThatThrownBy(() -> listener(new MatchCompletedResult.Applied(TOURNAMENT)).onQueueMessage("not json"))
                .isInstanceOf(UnreadableMessageException.class);
    }
}
