package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.player;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.domain.TournamentId;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, StubCatalog.class})
class TournamentRoundRobinFlowTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API = "/api/tournament/tournaments";

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        TestIdentity.trust(registry);
    }

    @Value("${local.server.port}")
    private int port;
    @Autowired
    private ManageRegistrationsUseCase registrations;
    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String manager = TestIdentity.manager(VENUE.value(), ORG_A.value());

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
        jdbc.execute("truncate table tournament.idempotency");
    }

    private HttpResponse<String> send(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + token);
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json").method(method,
                    HttpRequest.BodyPublishers.ofString(body));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> create(String format, int minParticipants) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + API))
                .header("Authorization", "Bearer " + manager)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"organizationId\":\"" + ORG_A.value()
                        + "\",\"venueIds\":[\"" + VENUE.value() + "\"],\"gameTypeId\":\"" + CHESS.value() + "\",\"name\":\"League\",\"format\":" + format
                        + ",\"minParticipants\":" + minParticipants + "}"))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode json(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    private String openLeague(String format, int minParticipants) throws Exception {
        HttpResponse<String> created = create(format, minParticipants);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        String path = API + "/" + json(created).get("id").asString();
        assertThat(send("POST", path + "/publish", manager, null).statusCode()).isEqualTo(200);
        return path;
    }

    private void join(String path, int players) {
        TournamentId id = new TournamentId(UUID.fromString(path.substring(path.lastIndexOf('/') + 1)));
        for (int index = 1; index <= players; index++) {
            registrations.register(playerCaller(index), id, new NewRegistration("Player " + index, null));
        }
    }

    private List<JsonNode> matches(String path) throws Exception {
        List<JsonNode> matches = new ArrayList<>();
        json(send("GET", path + "/matches?limit=500", manager, null)).forEach(matches::add);
        return matches;
    }

    private HttpResponse<String> result(String path, JsonNode match, String body) throws Exception {
        return send("PUT", path + "/matches/" + match.get("id").asString() + "/result", manager, body);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from tournament." + table, Integer.class);
    }

    @Test
    void aManagerRunsALeagueWithDrawsToTheEnd() throws Exception {
        HttpResponse<String> created = create("{\"type\":\"ROUND_ROBIN\"}", 3);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        assertThat(json(created).get("format").get("type").asString()).isEqualTo("ROUND_ROBIN");
        assertThat(json(created).get("format").get("legs").asInt()).isEqualTo(1);
        assertThat(json(created).get("format").has("seeding")).isFalse();
        String path = API + "/" + json(created).get("id").asString();
        assertThat(send("POST", path + "/publish", manager, null).statusCode()).isEqualTo(200);
        join(path, 3);

        HttpResponse<String> started = send("POST", path + "/start", manager, null);
        assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
        assertThat(json(started).get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(json(started).get("currentRound").asInt()).isEqualTo(1);

        List<JsonNode> matches = matches(path);
        assertThat(matches).hasSize(3);
        assertThat(matches).allSatisfy(match -> {
            assertThat(match.get("status").asString()).isEqualTo("READY");
            assertThat(match.has("advancesTo")).isFalse();
            assertThat(match.get("thirdPlace").asBoolean()).isFalse();
        });

        HttpResponse<String> drawn = result(path, matches.get(0), "{\"redScore\":1,\"blueScore\":1}");
        assertThat(drawn.statusCode()).as(drawn.body()).isEqualTo(200);
        assertThat(json(drawn).get("status").asString()).isEqualTo("COMPLETED");
        assertThat(json(drawn).get("result").has("winnerSide")).isFalse();
        HttpResponse<String> won = result(path, matches.get(1),
                "{\"winnerSide\":\"RED\",\"redScore\":3,\"blueScore\":0}");
        assertThat(won.statusCode()).as(won.body()).isEqualTo(200);
        assertThat(json(send("GET", path, manager, null)).get("status").asString()).isEqualTo("IN_PROGRESS");

        HttpResponse<String> last = result(path, matches.get(2),
                "{\"winnerSide\":\"BLUE\",\"redScore\":0,\"blueScore\":2}");
        assertThat(last.statusCode()).as(last.body()).isEqualTo(200);
        JsonNode done = json(send("GET", path, manager, null));
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.has("completedAt")).isTrue();
        assertThat(done.has("currentRound")).isFalse();

        JsonNode standings = json(send("GET", path + "/standings", manager, null));
        assertThat(standings).hasSize(3);
        int draws = 0;
        int previousRank = 0;
        for (JsonNode standing : standings) {
            draws += standing.get("draws").asInt();
            assertThat(standing.get("played").asInt()).isEqualTo(2);
            assertThat(standing.has("eliminatedInRound")).isFalse();
            assertThat(standing.get("rank").asInt()).isGreaterThanOrEqualTo(previousRank);
            previousRank = standing.get("rank").asInt();
        }
        assertThat(draws).isEqualTo(2);
        assertThat(standings.get(0).get("rank").asInt()).isEqualTo(1);
    }

    @Test
    void aManualResultCanBeCorrectedAfterTheEnd() throws Exception {
        String path = openLeague("{\"type\":\"ROUND_ROBIN\"}", 2);
        join(path, 2);
        send("POST", path + "/start", manager, null);
        JsonNode only = matches(path).get(0);
        assertThat(result(path, only, "{\"winnerSide\":\"RED\",\"redScore\":1,\"blueScore\":0}").statusCode())
                .isEqualTo(200);
        assertThat(json(send("GET", path, manager, null)).get("status").asString()).isEqualTo("COMPLETED");

        HttpResponse<String> corrected = result(path, only, "{\"redScore\":2,\"blueScore\":2}");

        assertThat(corrected.statusCode()).as(corrected.body()).isEqualTo(200);
        assertThat(json(corrected).get("result").has("winnerSide")).isFalse();
        assertThat(json(send("GET", path, manager, null)).get("status").asString()).isEqualTo("COMPLETED");
        JsonNode standings = json(send("GET", path + "/standings", manager, null));
        assertThat(standings.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(standings.get(1).get("rank").asInt()).isEqualTo(1);
    }

    @Test
    void twoLegsDoubleTheMatchesAndTheRounds() throws Exception {
        String path = openLeague("{\"type\":\"ROUND_ROBIN\",\"legs\":2}", 2);
        join(path, 4);

        assertThat(send("POST", path + "/start", manager, null).statusCode()).isEqualTo(200);

        List<JsonNode> matches = matches(path);
        assertThat(matches).hasSize(12);
        assertThat(matches.stream().mapToInt(match -> match.get("round").asInt()).max().getAsInt()).isEqualTo(6);
        assertThat(count("tournament_match")).isEqualTo(12);
    }

    @Test
    void theLegsAreStoredOnlyForARoundRobin() throws Exception {
        openLeague("{\"type\":\"ROUND_ROBIN\",\"legs\":2}", 2);

        assertThat(jdbc.queryForObject("select legs from tournament.tournament", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select format from tournament.tournament", String.class))
                .isEqualTo("ROUND_ROBIN");
    }

    @Test
    void aRoundRobinTakesThirtyTwoAndNoMore() throws Exception {
        String path = openLeague("{\"type\":\"ROUND_ROBIN\"}", 2);
        join(path, 32);

        HttpResponse<String> thirtyThird = send("POST", path + "/registrations", TestIdentity.player(player(33).value()),
                "{\"displayName\":\"Player 33\"}");

        assertThat(thirtyThird.statusCode()).as(thirtyThird.body()).isEqualTo(409);
        assertThat(send("POST", path + "/start", manager, null).statusCode()).isEqualTo(200);
        assertThat(matches(path)).hasSize(496);
    }

    @Test
    void theSwissSystemIsNotSupportedYet() throws Exception {
        HttpResponse<String> created = create("{\"type\":\"SWISS\",\"rounds\":4}", 2);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(400);

        String path = openLeague("{\"type\":\"ROUND_ROBIN\"}", 2);
        assertThat(send("PATCH", path, manager, "{\"format\":{\"type\":\"SWISS\",\"rounds\":4}}").statusCode())
                .isEqualTo(400);
        assertThat(count("tournament")).isEqualTo(1);
    }

    @Test
    void theFormatChangesOnlyInADraft() throws Exception {
        HttpResponse<String> created = create("{\"type\":\"SINGLE_ELIMINATION\"}", 2);
        String draft = API + "/" + json(created).get("id").asString();

        HttpResponse<String> changed = send("PATCH", draft, manager,
                "{\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":2}}");

        assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
        assertThat(json(changed).get("format").get("type").asString()).isEqualTo("ROUND_ROBIN");
        assertThat(json(changed).get("format").get("legs").asInt()).isEqualTo(2);
        assertThat(send("POST", draft + "/publish", manager, null).statusCode()).isEqualTo(200);
        join(draft, 2);
        assertThat(send("PATCH", draft, manager, "{\"format\":{\"type\":\"SINGLE_ELIMINATION\"}}").statusCode())
                .isEqualTo(409);
    }

    @Test
    void aRoundRobinBackToSingleEliminationInADraft() throws Exception {
        HttpResponse<String> created = create("{\"type\":\"ROUND_ROBIN\",\"legs\":2}", 2);
        String draft = API + "/" + json(created).get("id").asString();

        HttpResponse<String> changed = send("PATCH", draft, manager,
                "{\"format\":{\"type\":\"SINGLE_ELIMINATION\",\"thirdPlaceMatch\":true}}");

        assertThat(changed.statusCode()).as(changed.body()).isEqualTo(200);
        assertThat(json(changed).get("format").get("type").asString()).isEqualTo("SINGLE_ELIMINATION");
        assertThat(json(changed).get("format").has("legs")).isFalse();
        assertThat(jdbc.queryForList("select legs from tournament.tournament").get(0).get("legs")).isNull();
    }

    @Test
    void anInvalidNumberOfLegsIsRefused() throws Exception {
        assertThat(create("{\"type\":\"ROUND_ROBIN\",\"legs\":3}", 2).statusCode()).isEqualTo(400);
        assertThat(create("{\"type\":\"ROUND_ROBIN\",\"legs\":0}", 2).statusCode()).isEqualTo(400);
        assertThat(count("tournament")).isZero();
    }
}
