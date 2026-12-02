package com.connectedgames.tournament.adapters.in.web;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.roundRobin;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.Tournament;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(TournamentQueryController.class)
@Import(SecurityConfiguration.class)
class TournamentRoundRobinResponseTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID PLAYER = new UUID(2, 1);
    private static final TournamentId ID = new TournamentId(new UUID(20, 1));
    private static final String BASE = "/tournaments/" + ID.value();
    private static final String ONE = "/tournaments/{tournamentId}";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private QueryTournamentsUseCase queries;

    private JsonNode ok(String url, String contractPath) throws Exception {
        MockHttpServletResponse response = mvc.perform(get(url).with(JwtTokens.player(PLAYER))).andReturn()
                .getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        assertThat(CONTRACT.validateResponse("get", contractPath, 200, response.getContentAsString())).isEmpty();
        return JSON.readTree(response.getContentAsString());
    }

    private static Tournament running(int legs) {
        return started(withPlayers(roundRobin(1, ORG_A, CHESS, legs).publish(), 1, 2, 3, 4), 100);
    }

    private static Outcome manual(Side winner, int red, int blue) {
        return new Outcome(winner, red, blue, ResultSource.MANUAL, null, NOW.plusSeconds(60));
    }

    private static Set<String> names(JsonNode node) {
        return Set.copyOf(node.propertyNames());
    }

    @Test
    void theFormatOfARoundRobinHasTheLegsOnly() throws Exception {
        when(queries.get(any(), any())).thenReturn(running(2));

        JsonNode body = ok(BASE, ONE);

        assertThat(names(body.get("format"))).containsExactlyInAnyOrder("type", "legs");
        assertThat(body.get("format").get("type").asString()).isEqualTo("ROUND_ROBIN");
        assertThat(body.get("format").get("legs").asInt()).isEqualTo(2);
        assertThat(body.get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(body.get("currentRound").asInt()).isEqualTo(1);
    }

    @Test
    void aDraftRoundRobinIsAnsweredToo() throws Exception {
        when(queries.get(any(), any())).thenReturn(roundRobin(1, ORG_A, CHESS, 1));

        JsonNode body = ok(BASE, ONE);

        assertThat(body.get("format").get("legs").asInt()).isEqualTo(1);
        assertThat(body.has("currentRound")).isFalse();
    }

    @Test
    void theMatchesHaveNoDestination() throws Exception {
        Tournament tournament = running(1);
        when(queries.matches(any(), any(), any())).thenReturn(tournament.bracket().matches());

        JsonNode body = ok(BASE + "/matches", ONE + "/matches");

        assertThat(body).hasSize(6);
        for (JsonNode match : body) {
            assertThat(match.has("advancesTo")).isFalse();
            assertThat(match.get("thirdPlace").asBoolean()).isFalse();
            assertThat(match.get("status").asString()).isEqualTo("READY");
            assertThat(match.get("sides")).hasSize(2);
            assertThat(match.get("sides").get(0).has("participantId")).isTrue();
            assertThat(match.get("sides").get(1).has("participantId")).isTrue();
        }
    }

    @Test
    void aDrawHasNoWinner() throws Exception {
        Tournament tournament = running(1);
        TournamentMatch first = tournament.bracket().matches().get(0);
        Tournament played = tournament.recordResult(first.id(), manual(null, 2, 2), NOW.plusSeconds(60));
        List<TournamentMatch> matches = new ArrayList<>(played.bracket().matches());
        when(queries.match(any(), any(), any())).thenReturn(matches.get(0));

        JsonNode body = ok(BASE + "/matches/" + first.id().value(), ONE + "/matches/{tournamentMatchId}");

        assertThat(body.get("status").asString()).isEqualTo("COMPLETED");
        JsonNode result = body.get("result");
        assertThat(result.has("winnerSide")).isFalse();
        assertThat(result.get("redScore").asInt()).isEqualTo(2);
        assertThat(result.get("blueScore").asInt()).isEqualTo(2);
        assertThat(result.get("source").asString()).isEqualTo("MANUAL");
    }

    @Test
    void aWinHasAWinner() throws Exception {
        Tournament tournament = running(1);
        TournamentMatch first = tournament.bracket().matches().get(0);
        Tournament played = tournament.recordResult(first.id(), manual(Side.BLUE, 0, 3), NOW.plusSeconds(60));
        when(queries.match(any(), any(), any())).thenReturn(played.bracket().matches().get(0));

        JsonNode body = ok(BASE + "/matches/" + first.id().value(), ONE + "/matches/{tournamentMatchId}");

        assertThat(body.get("result").get("winnerSide").asString()).isEqualTo("BLUE");
    }

    @Test
    void theStandingsCountDrawsAndNeverCarryARound() throws Exception {
        Tournament tournament = running(1);
        List<TournamentMatch> matches = tournament.bracket().matches();
        Tournament played = tournament
                .recordResult(matches.get(0).id(), manual(null, 1, 1), NOW.plusSeconds(60))
                .recordResult(matches.get(1).id(), manual(Side.RED, 3, 0), NOW.plusSeconds(61));
        when(queries.standings(any(), any())).thenReturn(played.standings());

        JsonNode body = ok(BASE + "/standings", ONE + "/standings");

        assertThat(body).hasSize(4);
        for (JsonNode standing : body) {
            assertThat(standing.has("eliminatedInRound")).isFalse();
        }
        assertThat(body.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(body.get(0).get("wins").asInt()).isEqualTo(1);
        assertThat(body.get(0).get("points").decimalValue()).isEqualByComparingTo("3");
        int draws = 0;
        for (JsonNode standing : body) {
            draws += standing.get("draws").asInt();
        }
        assertThat(draws).isEqualTo(2);
    }
}
