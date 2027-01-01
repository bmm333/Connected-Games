package com.connectedgames.tournament.adapters.in.mqtt;

import static com.connectedgames.tournament.adapters.in.mqtt.Messages.GAME_TYPE;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.TABLE;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.VENUE;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.changed;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.expected;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.json;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.message;
import static com.connectedgames.tournament.adapters.in.mqtt.Messages.side;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.VenueId;

class MatchCompletedParserTest {

    private final MatchCompletedParser parser = new MatchCompletedParser();

    @Test
    void readsEveryFieldTheTournamentNeeds() {
        assertThat(parser.parse(json(message()))).isEqualTo(expected());
    }

    @Test
    void readsTheVenueTheTableAndTheGameTypeWhereTheMatchWasPlayed() {
        CompletedMatch event = parser.parse(json(message()));

        assertThat(event.venueId()).isEqualTo(new VenueId(VENUE));
        assertThat(event.tableId()).isEqualTo(new TableId(TABLE));
        assertThat(event.gameTypeId()).isEqualTo(new GameTypeId(GAME_TYPE));
    }

    @Test
    void aMessageWithoutVenueTableAndGameTypeIsStillRead() {
        String payload = changed(m -> {
            m.remove("venueId");
            m.remove("tableId");
            m.remove("gameTypeId");
        });

        CompletedMatch event = parser.parse(payload);

        assertThat(event.venueId()).isNull();
        assertThat(event.tableId()).isNull();
        assertThat(event.gameTypeId()).isNull();
        assertThat(event.matchId()).isEqualTo(expected().matchId());
        assertThat(event.tournamentMatchId()).isEqualTo(expected().tournamentMatchId());
    }

    @Test
    void aNullVenueTableAndGameTypeAreMissing() {
        String payload = changed(m -> {
            m.put("venueId", null);
            m.put("tableId", null);
            m.put("gameTypeId", null);
        });

        CompletedMatch event = parser.parse(payload);

        assertThat(event.venueId()).isNull();
        assertThat(event.tableId()).isNull();
        assertThat(event.gameTypeId()).isNull();
    }

    @Test
    void theOrderOfTheSidesDoesNotMatter() {
        String payload = changed(m -> m.put("sides", List.of(side("BLUE", "bob", 3), side("RED", "ada", 5))));

        assertThat(parser.parse(payload)).isEqualTo(expected());
    }

    @Test
    void ignoresTheFieldsItDoesNotKnow() {
        String payload = changed(m -> m.put("somethingNew", Map.of("a", 1)));

        assertThat(parser.parse(payload)).isEqualTo(expected());
    }

    @Test
    void aFriendlyDrawWithoutLoginHasNoLinkNoWinnerAndNoParticipants() {
        String payload = changed(m -> {
            m.remove("tournamentMatchId");
            m.remove("winnerSide");
            m.put("sides", List.of(side("RED", null, 4), side("BLUE", null, 4)));
        });

        CompletedMatch event = parser.parse(payload);

        assertThat(event.tournamentMatchId()).isNull();
        assertThat(event.winnerSide()).isNull();
        assertThat(event.red()).isNull();
        assertThat(event.blue()).isNull();
        assertThat(event.redScore()).isEqualTo(4);
        assertThat(event.blueScore()).isEqualTo(4);
    }

    @Test
    void theWinnerCanBeTheBlueSide() {
        assertThat(parser.parse(changed(m -> m.put("winnerSide", "BLUE"))).winnerSide()).isEqualTo(Side.BLUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SCORE_REACHED", "TIME_EXPIRED", "A_REASON_ADDED_LATER"})
    void onlyACancelledMatchIsCancelled(String reason) {
        assertThat(parser.parse(changed(m -> m.put("reason", reason))).cancelled()).isFalse();
    }

    @Test
    void readsACancelledMatch() {
        assertThat(parser.parse(changed(m -> m.put("reason", "CANCELLED"))).cancelled()).isTrue();
    }

    static Stream<Named<String>> unreadable() {
        return Stream.of(
                Named.of("not JSON", "not json"),
                Named.of("JSON null", "null"),
                Named.of("an array", "[]"),
                Named.of("an empty object", "{}"),
                Named.of("no tenant", changed(m -> m.remove("tenantId"))),
                Named.of("tenant not a UUID", changed(m -> m.put("tenantId", "acme"))),
                Named.of("no match", changed(m -> m.remove("matchId"))),
                Named.of("tournament match not a UUID", changed(m -> m.put("tournamentMatchId", "final"))),
                Named.of("venue not a UUID", changed(m -> m.put("venueId", "bar-belvedere"))),
                Named.of("table not a UUID", changed(m -> m.put("tableId", "table-2"))),
                Named.of("game type not a UUID", changed(m -> m.put("gameTypeId", "foosball"))),
                Named.of("no reason", changed(m -> m.remove("reason"))),
                Named.of("no end", changed(m -> m.remove("endedAt"))),
                Named.of("end not a date", changed(m -> m.put("endedAt", "yesterday"))),
                Named.of("unknown winner", changed(m -> m.put("winnerSide", "GREEN"))),
                Named.of("no sides", changed(m -> m.remove("sides"))),
                Named.of("a null side", changed(m -> m.put("sides", Arrays.asList((Object) null)))),
                Named.of("only the red side", changed(m -> m.put("sides", List.of(side("RED", "ada", 5))))),
                Named.of("only the blue side", changed(m -> m.put("sides", List.of(side("BLUE", "bob", 5))))),
                Named.of("two red sides", changed(m -> m.put("sides",
                        List.of(side("RED", "ada", 5), side("RED", "eve", 1), side("BLUE", "bob", 3))))),
                Named.of("no red score",
                        changed(m -> m.put("sides", List.of(side("RED", "ada", null), side("BLUE", "bob", 3))))),
                Named.of("no blue score",
                        changed(m -> m.put("sides", List.of(side("RED", "ada", 5), side("BLUE", "bob", null))))),
                Named.of("blank participant",
                        changed(m -> m.put("sides", List.of(side("RED", " ", 5), side("BLUE", "bob", 3))))));
    }

    @ParameterizedTest
    @MethodSource("unreadable")
    void refusesWhatItCannotRead(String payload) {
        assertThatThrownBy(() -> parser.parse(payload))
                .isInstanceOf(UnreadableMessageException.class)
                .hasMessageStartingWith("Not a valid MatchCompleted: ");
    }
}
