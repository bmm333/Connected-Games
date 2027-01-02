package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.ADMIN;
import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL_TABLE;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_A2;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.player;
import static com.connectedgames.tournament.application.AppFixtures.playerCaller;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
import com.connectedgames.tournament.application.port.in.ApplyMatchCompletedUseCase;
import com.connectedgames.tournament.application.port.in.CompletedMatch;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, StubCatalog.class})
class TournamentApiFlowTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API = "/api/tournament/tournaments/";

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        TestIdentity.trust(registry);
    }

    @Value("${local.server.port}")
    private int port;
    @Autowired
    private ManageTournamentUseCase tournaments;
    @Autowired
    private ManageRegistrationsUseCase registrations;
    @Autowired
    private ApplyMatchCompletedUseCase completed;
    @Autowired
    private JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String manager = TestIdentity.manager(VENUE.value(), ORG_A.value());
    private final String otherManager = TestIdentity.manager(VENUE_B.value(), ORG_B.value());

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
    }

    private static String playerToken(int index) {
        return TestIdentity.player(player(index).value());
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

    private HttpResponse<String> send(String method, String path, String token) throws Exception {
        return send(method, path, token, null);
    }

    private static JsonNode body(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    private static String path(TournamentId id) {
        return API + id.value();
    }

    private TournamentId draft(GameTypeId game) {
        return tournaments.create(MANAGER_A, new NewTournament(ORG_A, Set.of(VENUE), game, "Winter cup", null,
                new SingleEliminationSpec(Seeding.MANUAL, false), ScoringPolicy.DEFAULT, 2, null, null, null)).id();
    }

    private TournamentId startedOverTwoVenues() {
        TournamentId id = tournaments.create(ADMIN, new NewTournament(ORG_A, Set.of(VENUE, VENUE_A2), CHESS,
                "Two bars cup", null, new SingleEliminationSpec(Seeding.MANUAL, false), ScoringPolicy.DEFAULT, 2,
                null, null, null)).id();
        tournaments.publish(ADMIN, id);
        register(id, 1);
        register(id, 2);
        tournaments.start(ADMIN, id);
        return id;
    }

    private TournamentId started(int players) {
        TournamentId id = published();
        for (int index = 1; index <= players; index++) {
            register(id, index);
        }
        tournaments.start(MANAGER_A, id);
        return id;
    }

    private TournamentId published() {
        TournamentId id = draft(CHESS);
        tournaments.publish(MANAGER_A, id);
        return id;
    }

    private UUID register(TournamentId id, int index) {
        return registrations.register(playerCaller(index), id, new NewRegistration("Player " + index, null)).id()
                .value();
    }

    private List<JsonNode> matches(TournamentId id, String query) throws Exception {
        List<JsonNode> matches = new ArrayList<>();
        body(send("GET", path(id) + "/matches" + query, manager)).forEach(matches::add);
        return matches;
    }

    private HttpResponse<String> onTable(TournamentId id, String matchId, String token, VenueId venue, TableId table)
            throws Exception {
        return send("PUT", path(id) + "/matches/" + matchId + "/table", token,
                "{\"venueId\":\"" + venue.value() + "\",\"tableId\":\"" + table.value() + "\"}");
    }

    private HttpResponse<String> result(TournamentId id, String matchId, String winner) throws Exception {
        return send("PUT", path(id) + "/matches/" + matchId + "/result", manager,
                "{\"winnerSide\":\"" + winner + "\",\"redScore\":5,\"blueScore\":1}");
    }

    @Test
    void aManagerRunsATournamentFromDraftToTheFinal() throws Exception {
        TournamentId id = draft(CHESS);

        HttpResponse<String> renamed = send("PATCH", path(id), manager, "{\"name\":\"Spring cup\",\"maxParticipants\":8}");
        assertThat(renamed.statusCode()).isEqualTo(200);
        assertThat(body(renamed).get("name").asString()).isEqualTo("Spring cup");
        assertThat(body(renamed).get("maxParticipants").asInt()).isEqualTo(8);
        assertThat(send("PATCH", path(id), playerToken(1), "{\"name\":\"x\"}").statusCode()).isEqualTo(404);
        assertThat(send("PATCH", path(id), otherManager, "{\"name\":\"x\"}").statusCode()).isEqualTo(404);

        HttpResponse<String> opened = send("POST", path(id) + "/publish", manager);
        assertThat(opened.statusCode()).isEqualTo(200);
        assertThat(body(opened).get("status").asString()).isEqualTo("REGISTRATION_OPEN");
        assertThat(send("POST", path(id) + "/publish", manager).statusCode()).isEqualTo(200);

        List<UUID> registered = new ArrayList<>();
        for (int index = 1; index <= 4; index++) {
            registered.add(register(id, index));
        }
        assertThat(send("PATCH", path(id) + "/registrations/" + registered.get(0), manager, "{\"seed\":1}")
                .statusCode()).isEqualTo(200);
        assertThat(send("PATCH", path(id) + "/registrations/" + registered.get(1), manager, "{\"seed\":1}")
                .statusCode()).isEqualTo(409);
        assertThat(send("PATCH", path(id) + "/registrations/" + registered.get(0), manager, "{\"seed\":null}")
                .statusCode()).isEqualTo(200);

        HttpResponse<String> started = send("POST", path(id) + "/start", manager);
        assertThat(started.statusCode()).isEqualTo(200);
        assertThat(body(started).get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(body(started).get("currentRound").asInt()).isEqualTo(1);
        HttpResponse<String> again = send("POST", path(id) + "/start", manager);
        assertThat(again.statusCode()).isEqualTo(200);
        assertThat(body(again).get("startedAt")).isEqualTo(body(started).get("startedAt"));

        List<JsonNode> firstRound = matches(id, "?round=1");
        assertThat(firstRound).hasSize(2);
        for (JsonNode match : firstRound) {
            HttpResponse<String> played = result(id, match.get("id").asString(), "RED");
            assertThat(played.statusCode()).isEqualTo(200);
            assertThat(body(played).get("status").asString()).isEqualTo("COMPLETED");
            assertThat(body(played).get("result").get("source").asString()).isEqualTo("MANUAL");
            assertThat(result(id, match.get("id").asString(), "RED").statusCode()).isEqualTo(200);
        }

        JsonNode finalMatch = matches(id, "?round=2").get(0);
        assertThat(finalMatch.get("status").asString()).isEqualTo("READY");
        String champion = finalMatch.get("sides").get(0).get("participantId").asString();
        assertThat(result(id, finalMatch.get("id").asString(), "RED").statusCode()).isEqualTo(200);

        JsonNode done = body(send("GET", path(id), playerToken(1)));
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.has("completedAt")).isTrue();
        assertThat(done.has("currentRound")).isFalse();
        JsonNode standings = body(send("GET", path(id) + "/standings", playerToken(1)));
        assertThat(standings.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(standings.get(0).get("participantId").asString()).isEqualTo(champion);
        assertThat(send("POST", path(id) + "/cancel", manager).statusCode()).isEqualTo(409);
    }

    @Test
    void onlyAManagerOfTheOrganizationCanChangeIt() throws Exception {
        TournamentId id = published();
        UUID registration = register(id, 1);
        register(id, 2);
        String anyMatch = UUID.randomUUID().toString();

        for (String token : List.of(playerToken(1), otherManager)) {
            assertThat(send("PATCH", path(id), token, "{\"name\":\"x\"}").statusCode()).isEqualTo(403);
            assertThat(send("DELETE", path(id), token).statusCode()).isEqualTo(403);
            assertThat(send("POST", path(id) + "/publish", token).statusCode()).isEqualTo(403);
            assertThat(send("POST", path(id) + "/start", token).statusCode()).isEqualTo(403);
            assertThat(send("POST", path(id) + "/cancel", token).statusCode()).isEqualTo(403);
            assertThat(send("PATCH", path(id) + "/registrations/" + registration, token, "{\"seed\":1}")
                    .statusCode()).isEqualTo(403);
            assertThat(send("PUT", path(id) + "/matches/" + anyMatch + "/result", token,
                    "{\"redScore\":1,\"blueScore\":0}").statusCode()).isEqualTo(403);
            assertThat(onTable(id, anyMatch, token, VENUE, TABLE).statusCode()).isEqualTo(403);
            assertThat(send("GET", path(id) + "/rejected-results", token).statusCode()).isEqualTo(403);
            assertThat(send("GET", path(id), token).statusCode()).isEqualTo(200);
        }
    }

    @Test
    void aPlayerWithdrawsItselfAndNobodyElse() throws Exception {
        TournamentId id = published();
        UUID first = register(id, 1);
        UUID second = register(id, 2);
        UUID third = register(id, 3);
        register(id, 4);

        assertThat(send("DELETE", path(id) + "/registrations/" + first, playerToken(3)).statusCode()).isEqualTo(403);
        HttpResponse<String> own = send("DELETE", path(id) + "/registrations/" + first, playerToken(1));
        assertThat(own.statusCode()).isEqualTo(204);
        assertThat(own.body()).isEmpty();
        assertThat(send("DELETE", path(id) + "/registrations/" + second, manager).statusCode()).isEqualTo(204);
        assertThat(send("DELETE", path(id) + "/registrations/" + second, manager).statusCode()).isEqualTo(404);
        assertThat(body(send("GET", path(id), manager)).get("registeredCount").asInt()).isEqualTo(2);

        tournaments.start(MANAGER_A, id);

        assertThat(send("DELETE", path(id) + "/registrations/" + third, playerToken(3)).statusCode())
                .isEqualTo(409);
    }

    @Test
    void whatTheStateDoesNotAllowIsAConflict() throws Exception {
        TournamentId id = published();
        register(id, 1);

        assertThat(send("POST", path(id) + "/start", manager).statusCode()).isEqualTo(409);
        assertThat(send("DELETE", path(id), manager).statusCode()).isEqualTo(409);
        assertThat(send("PATCH", path(id), manager, "{\"gameTypeId\":\"" + FOOSBALL.value() + "\"}")
                .statusCode()).isEqualTo(409);

        UUID second = register(id, 2);
        register(id, 3);
        register(id, 4);
        tournaments.start(MANAGER_A, id);
        assertThat(send("DELETE", path(id) + "/registrations/" + second, manager).statusCode()).isEqualTo(409);
        assertThat(send("PATCH", path(id), manager, "{\"minParticipants\":3}").statusCode()).isEqualTo(409);

        JsonNode pending = matches(id, "?status=PENDING").get(0);
        assertThat(result(id, pending.get("id").asString(), "RED").statusCode()).isEqualTo(409);
        assertThat(send("PUT", path(id) + "/matches/" + pending.get("id").asString() + "/result", manager,
                "{\"redScore\":2,\"blueScore\":2}").statusCode()).isEqualTo(400);
        assertThat(send("PUT", path(id) + "/matches/" + UUID.randomUUID() + "/result", manager,
                "{\"redScore\":2,\"blueScore\":1,\"winnerSide\":\"RED\"}").statusCode()).isEqualTo(404);
    }

    @Test
    void aResultThatCameFromAMatchCannotBeReplaced() throws Exception {
        TournamentId id = started(2);
        JsonNode match = matches(id, "").get(0);
        assertThat(onTable(id, match.get("id").asString(), manager, VENUE, TABLE).statusCode()).isEqualTo(200);
        completed.apply(new CompletedMatch(ORG_A, VENUE, TABLE, CHESS, new MatchId(new UUID(30, 1)),
                new com.connectedgames.tournament.domain.TournamentMatchId(UUID.fromString(match.get("id").asString())),
                false, Side.BLUE, new com.connectedgames.tournament.domain.ParticipantId(
                        match.get("sides").get(0).get("participantId").asString()),
                new com.connectedgames.tournament.domain.ParticipantId(
                        match.get("sides").get(1).get("participantId").asString()),
                3, 5, Instant.parse("2026-11-29T10:00:00Z")));

        HttpResponse<String> replaced = result(id, match.get("id").asString(), "RED");

        assertThat(replaced.statusCode()).isEqualTo(409);
        assertThat(replaced.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        JsonNode recorded = body(send("GET", path(id) + "/matches/" + match.get("id").asString(), manager))
                .get("result");
        assertThat(recorded.get("source").asString()).isEqualTo("MATCH");
        assertThat(recorded.get("venueId").asString()).isEqualTo(VENUE.value().toString());
        assertThat(recorded.get("tableId").asString()).isEqualTo(TABLE.value().toString());
        assertThat(send("DELETE", path(id) + "/matches/" + match.get("id").asString() + "/table", manager)
                .statusCode()).isEqualTo(409);
    }

    @Test
    void aManagerPutsAReadyMatchOnATableAndTheVenueListsIt() throws Exception {
        TournamentId id = started(4);
        String semifinal = matches(id, "?round=1").get(0).get("id").asString();

        HttpResponse<String> placed = onTable(id, semifinal, manager, VENUE, TABLE);

        assertThat(placed.statusCode()).isEqualTo(200);
        assertThat(body(placed).get("id").asString()).isEqualTo(semifinal);
        assertThat(body(placed).get("status").asString()).isEqualTo("READY");
        assertThat(body(placed).get("table").get("venueId").asString()).isEqualTo(VENUE.value().toString());
        assertThat(body(placed).get("table").get("tableId").asString()).isEqualTo(TABLE.value().toString());
        assertThat(onTable(id, semifinal, manager, VENUE, TABLE).statusCode()).isEqualTo(200);
        assertThat(matches(id, "?venueId=" + VENUE.value())).extracting(match -> match.get("id").asString())
                .containsExactly(semifinal);
        assertThat(matches(id, "?venueId=" + VENUE_B.value())).isEmpty();

        HttpResponse<String> freed = send("DELETE", path(id) + "/matches/" + semifinal + "/table", manager);

        assertThat(freed.statusCode()).isEqualTo(200);
        assertThat(body(freed).has("table")).isFalse();
        assertThat(matches(id, "?venueId=" + VENUE.value())).isEmpty();
    }

    @Test
    void onlyTheOrganizerOrAManagerOfTheVenuePutsAMatchOnItsTables() throws Exception {
        TournamentId id = startedOverTwoVenues();
        String decider = matches(id, "").get(0).get("id").asString();
        String secondBar = TestIdentity.manager(VENUE_A2.value(), ORG_A.value());
        String sameVenueOtherOrganization = TestIdentity.manager(VENUE.value(), ORG_B.value());

        assertThat(onTable(id, decider, otherManager, VENUE, TABLE).statusCode()).isEqualTo(403);
        assertThat(onTable(id, decider, otherManager, VENUE_B, TABLE_B).statusCode()).isEqualTo(403);
        assertThat(onTable(id, decider, sameVenueOtherOrganization, VENUE, TABLE).statusCode()).isEqualTo(403);
        assertThat(onTable(id, decider, playerToken(1), VENUE, TABLE).statusCode()).isEqualTo(403);
        assertThat(onTable(id, decider, secondBar, VENUE, TABLE).statusCode()).isEqualTo(403);
        HttpResponse<String> placed = onTable(id, decider, secondBar, VENUE_A2, TABLE_A2);
        assertThat(placed.statusCode()).isEqualTo(200);
        assertThat(body(placed).get("table").get("venueId").asString()).isEqualTo(VENUE_A2.value().toString());
        assertThat(send("DELETE", path(id) + "/matches/" + decider + "/table", playerToken(1)).statusCode())
                .isEqualTo(403);
        assertThat(send("DELETE", path(id) + "/matches/" + decider + "/table", otherManager).statusCode())
                .isEqualTo(403);
        assertThat(send("GET", path(id) + "/rejected-results", secondBar).statusCode()).isEqualTo(200);
        assertThat(body(send("GET", path(id) + "/matches/" + decider, manager)).get("table").get("tableId")
                .asString()).isEqualTo(TABLE_A2.value().toString());
    }

    @Test
    void aMatchThatIsNotReadyCannotBePutOnATable() throws Exception {
        TournamentId open = published();
        TournamentId id = started(4);
        JsonNode pending = matches(id, "?status=PENDING").get(0);

        assertThat(onTable(id, pending.get("id").asString(), manager, VENUE, TABLE).statusCode()).isEqualTo(409);
        assertThat(onTable(open, UUID.randomUUID().toString(), manager, VENUE, TABLE).statusCode()).isEqualTo(409);
        assertThat(onTable(id, UUID.randomUUID().toString(), manager, VENUE, TABLE).statusCode()).isEqualTo(404);
        assertThat(body(send("GET", path(id) + "/matches/" + pending.get("id").asString(), manager)).has("table"))
                .isFalse();
    }

    @Test
    void aTableThatIsNotForTheTournamentIsABadRequest() throws Exception {
        TournamentId id = started(2);
        String decider = matches(id, "").get(0).get("id").asString();

        assertThat(onTable(id, decider, manager, VENUE, FOOSBALL_TABLE).statusCode()).isEqualTo(400);
        assertThat(onTable(id, decider, manager, VENUE, new TableId(UUID.randomUUID())).statusCode()).isEqualTo(400);
        assertThat(onTable(id, decider, manager, VENUE_B, TABLE_B).statusCode()).isEqualTo(400);
        assertThat(send("PUT", path(id) + "/matches/" + decider + "/table", manager,
                "{\"venueId\":\"" + VENUE.value() + "\"}").statusCode()).isEqualTo(400);
        assertThat(body(send("GET", path(id) + "/matches/" + decider, manager)).has("table")).isFalse();
    }

    @Test
    void aDraftCanBeDeleted() throws Exception {
        TournamentId id = draft(CHESS);

        assertThat(send("DELETE", path(id), manager).statusCode()).isEqualTo(204);
        assertThat(send("GET", path(id), manager).statusCode()).isEqualTo(404);
    }

    @Test
    void theGameTypeIsCheckedWhenItChanges() throws Exception {
        TournamentId id = draft(CHESS);

        HttpResponse<String> unknown = send("PATCH", path(id), manager,
                "{\"gameTypeId\":\"" + StubCatalog.UNKNOWN.value() + "\"}");
        HttpResponse<String> down = send("PATCH", path(id), manager,
                "{\"gameTypeId\":\"" + StubCatalog.DOWN.value() + "\"}");
        HttpResponse<String> known = send("PATCH", path(id), manager,
                "{\"gameTypeId\":\"" + FOOSBALL.value() + "\"}");

        assertThat(unknown.statusCode()).isEqualTo(400);
        assertThat(down.statusCode()).isEqualTo(503);
        assertThat(down.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(known.statusCode()).isEqualTo(200);
        assertThat(body(known).get("gameTypeId").asString()).isEqualTo(FOOSBALL.value().toString());
    }
}
