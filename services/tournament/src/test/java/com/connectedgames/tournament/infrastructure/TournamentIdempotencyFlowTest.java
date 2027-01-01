package com.connectedgames.tournament.infrastructure;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.MANAGER_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.player;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.connectedgames.tournament.TestcontainersConfiguration;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.domain.GameTypeId;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, StubCatalog.class})
class TournamentIdempotencyFlowTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API = "/api/tournament/tournaments";
    private static final String REPLAYED = "Idempotent-Replayed";

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        TestIdentity.trust(registry);
    }

    @Value("${local.server.port}")
    private int port;
    @Autowired
    private ManageTournamentUseCase tournaments;
    @Autowired
    private IdempotencyPurge purge;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ScheduledAnnotationBeanPostProcessor scheduler;

    private final HttpClient http = HttpClient.newHttpClient();
    private final String manager = TestIdentity.manager(VENUE.value(), ORG_A.value());
    private final String ann = TestIdentity.player(player(1).value());
    private final String bob = TestIdentity.player(player(2).value());

    @BeforeEach
    void emptyTables() {
        jdbc.execute("truncate table tournament.tournament cascade");
        jdbc.execute("truncate table tournament.idempotency");
    }

    private HttpResponse<String> send(String method, String path, String token, UUID key, String body)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (key != null) {
            request.header("Idempotency-Key", key.toString());
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json").method(method,
                    HttpRequest.BodyPublishers.ofString(body));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> create(String token, UUID key, String body) throws Exception {
        return send("POST", API, token, key, body);
    }

    private HttpResponse<String> register(String path, String token, UUID key, String body) throws Exception {
        return send("POST", path + "/registrations", token, key, body);
    }

    private static String cup(String name, GameTypeId game) {
        return "{\"organizationId\":\"" + ORG_A.value() + "\",\"venueIds\":[\"" + VENUE.value() + "\"],\"gameTypeId\":\""
                + game.value() + "\",\"name\":\""
                + name + "\",\"format\":{\"type\":\"SINGLE_ELIMINATION\",\"seeding\":\"MANUAL\"}}";
    }

    private static JsonNode json(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    private static boolean replayed(HttpResponse<String> response) {
        return response.headers().firstValue(REPLAYED).map("true"::equals).orElse(false);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from tournament." + table, Integer.class);
    }

    private String openTournament() throws Exception {
        HttpResponse<String> created = create(manager, UUID.randomUUID(), cup("Winter cup", CHESS));
        String path = API + "/" + json(created).get("id").asString();
        assertThat(send("POST", path + "/publish", manager, null, null).statusCode()).isEqualTo(200);
        return path;
    }

    @Test
    void theSameKeyAndBodyGetTheSameTournamentWithoutCreatingAnother() throws Exception {
        UUID key = UUID.randomUUID();

        HttpResponse<String> first = create(manager, key, cup("Winter cup", CHESS));
        HttpResponse<String> second = create(manager, key, cup("Winter cup", CHESS));

        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
        assertThat(replayed(first)).isFalse();
        assertThat(replayed(second)).isTrue();
        assertThat(json(second)).isEqualTo(json(first));
        assertThat(count("tournament")).isEqualTo(1);
        assertThat(count("idempotency")).isEqualTo(1);
    }

    @Test
    void aReplayShowsTheTournamentAsItIsNow() throws Exception {
        UUID key = UUID.randomUUID();
        JsonNode first = json(create(manager, key, cup("Winter cup", CHESS)));
        String path = API + "/" + first.get("id").asString();
        send("POST", path + "/publish", manager, null, null);

        HttpResponse<String> again = create(manager, key, cup("Winter cup", CHESS));

        assertThat(again.statusCode()).isEqualTo(201);
        assertThat(replayed(again)).isTrue();
        assertThat(json(again).get("id")).isEqualTo(first.get("id"));
        assertThat(json(again).get("status").asString()).isEqualTo("REGISTRATION_OPEN");
    }

    @Test
    void theSameKeyWithAnotherBodyIsRefused() throws Exception {
        UUID key = UUID.randomUUID();
        create(manager, key, cup("Winter cup", CHESS));

        HttpResponse<String> other = create(manager, key, cup("Spring cup", CHESS));

        assertThat(other.statusCode()).as(other.body()).isEqualTo(422);
        assertThat(other.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(count("tournament")).isEqualTo(1);
    }

    @Test
    void theKeyBelongsToTheCaller() throws Exception {
        UUID key = UUID.randomUUID();
        String colleague = TestIdentity.manager(VENUE.value(), ORG_A.value());

        HttpResponse<String> mine = create(manager, key, cup("Winter cup", CHESS));
        HttpResponse<String> theirs = create(colleague, key, cup("Winter cup", CHESS));

        assertThat(theirs.statusCode()).isEqualTo(201);
        assertThat(replayed(theirs)).isFalse();
        assertThat(json(theirs).get("id")).isNotEqualTo(json(mine).get("id"));
        assertThat(count("tournament")).isEqualTo(2);
    }

    @Test
    void aCreationWithoutAValidKeyIsRefused() throws Exception {
        assertThat(create(manager, null, cup("Winter cup", CHESS)).statusCode()).isEqualTo(400);
        HttpResponse<String> malformed = send("POST", API, manager, null, cup("Winter cup", CHESS));
        assertThat(malformed.statusCode()).isEqualTo(400);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + API))
                .header("Authorization", "Bearer " + manager).header("Idempotency-Key", "not-a-uuid")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(cup("Winter cup", CHESS))).build();
        assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);
        assertThat(count("tournament")).isZero();
        assertThat(count("idempotency")).isZero();
    }

    @Test
    void creatingNeedsAManagerOfTheOrganization() throws Exception {
        UUID key = UUID.randomUUID();

        assertThat(create(null, key, cup("Winter cup", CHESS)).statusCode()).isEqualTo(401);
        assertThat(create(ann, key, cup("Winter cup", CHESS)).statusCode()).isEqualTo(403);
        assertThat(create(TestIdentity.manager(UUID.randomUUID(), ORG_A.value()), key, cup("Winter cup", CHESS)).statusCode())
                .isEqualTo(403);

        assertThat(count("tournament")).isZero();
        assertThat(count("idempotency")).isZero();
    }

    @Test
    void aFailedCreationDoesNotUseTheKey() throws Exception {
        UUID key = UUID.randomUUID();

        assertThat(create(manager, key, cup("Winter cup", StubCatalog.DOWN)).statusCode()).isEqualTo(503);
        assertThat(count("idempotency")).isZero();
        assertThat(create(manager, key, cup("Winter cup", StubCatalog.UNKNOWN)).statusCode()).isEqualTo(400);
        assertThat(count("idempotency")).isZero();
        HttpResponse<String> created = create(manager, key, cup("Winter cup", CHESS));

        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        assertThat(replayed(created)).isFalse();
        assertThat(count("tournament")).isEqualTo(1);
        assertThat(count("idempotency")).isEqualTo(1);
    }

    @Test
    void aReplayOfADeletedTournamentIsNotFound() throws Exception {
        UUID key = UUID.randomUUID();
        JsonNode first = json(create(manager, key, cup("Winter cup", CHESS)));
        assertThat(send("DELETE", API + "/" + first.get("id").asString(), manager, null, null).statusCode())
                .isEqualTo(204);

        HttpResponse<String> again = create(manager, key, cup("Winter cup", CHESS));

        assertThat(again.statusCode()).as(again.body()).isEqualTo(404);
        assertThat(count("tournament")).isZero();
    }

    @Test
    void afterTwentyFourHoursTheKeyCreatesAgain() throws Exception {
        UUID key = UUID.randomUUID();
        JsonNode first = json(create(manager, key, cup("Winter cup", CHESS)));
        jdbc.update("update tournament.idempotency set created_at = now() - interval '25 hours'");

        HttpResponse<String> again = create(manager, key, cup("Winter cup", CHESS));

        assertThat(again.statusCode()).isEqualTo(201);
        assertThat(replayed(again)).isFalse();
        assertThat(json(again).get("id")).isNotEqualTo(first.get("id"));
        assertThat(count("tournament")).isEqualTo(2);
        assertThat(count("idempotency")).isEqualTo(1);
    }

    @Test
    void justInsideTwentyFourHoursTheKeyStillReplays() throws Exception {
        UUID key = UUID.randomUUID();
        create(manager, key, cup("Winter cup", CHESS));
        jdbc.update("update tournament.idempotency set created_at = now() - interval '23 hours'");

        assertThat(replayed(create(manager, key, cup("Winter cup", CHESS)))).isTrue();
        assertThat(count("tournament")).isEqualTo(1);
    }

    @Test
    void manyCallsAtTheSameTimeCreateOneTournament() throws Exception {
        UUID key = UUID.randomUUID();
        int callers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> calls = new ArrayList<>();
        for (int index = 0; index < callers; index++) {
            calls.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return create(manager, key, cup("Winter cup", CHESS));
            }));
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        List<HttpResponse<String>> responses = new ArrayList<>();
        for (Future<HttpResponse<String>> call : calls) {
            responses.add(call.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(responses).allSatisfy(response -> assertThat(response.statusCode()).as(response.body())
                .isEqualTo(201));
        assertThat(responses.stream().map(response -> json(response).get("id").asString()).distinct()).hasSize(1);
        assertThat(responses.stream().filter(TournamentIdempotencyFlowTest::replayed).count()).isEqualTo(callers - 1);
        assertThat(count("tournament")).isEqualTo(1);
        assertThat(count("idempotency")).isEqualTo(1);
    }

    @Test
    void aPlayerRegistersOnceWhateverTheRetries() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();

        HttpResponse<String> first = register(path, ann, key, "{\"displayName\":\"Ann\"}");
        HttpResponse<String> second = register(path, ann, key, "{\"displayName\":\"Ann\"}");

        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
        assertThat(replayed(first)).isFalse();
        assertThat(replayed(second)).isTrue();
        assertThat(json(second)).isEqualTo(json(first));
        assertThat(count("registration")).isEqualTo(1);
    }

    @Test
    void withoutAKeyThePlayerAlreadyRegisteredGetsAConflict() throws Exception {
        String path = openTournament();
        int keys = count("idempotency");
        assertThat(register(path, ann, null, "{\"displayName\":\"Ann\"}").statusCode()).isEqualTo(201);

        assertThat(register(path, ann, null, "{\"displayName\":\"Ann\"}").statusCode()).isEqualTo(409);
        assertThat(register(path, ann, UUID.randomUUID(), "{\"displayName\":\"Ann\"}").statusCode()).isEqualTo(409);

        assertThat(count("registration")).isEqualTo(1);
        assertThat(count("idempotency")).isEqualTo(keys);
    }

    @Test
    void aRegistrationThatFailedDoesNotUseTheKey() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();
        JsonNode registered = json(register(path, ann, null, "{\"displayName\":\"Ann\"}"));
        assertThat(register(path, ann, key, "{\"displayName\":\"Ann\"}").statusCode()).isEqualTo(409);
        assertThat(send("DELETE", path + "/registrations/" + registered.get("id").asString(), ann, null, null)
                .statusCode()).isEqualTo(204);

        HttpResponse<String> again = register(path, ann, key, "{\"displayName\":\"Ann\"}");

        assertThat(again.statusCode()).as(again.body()).isEqualTo(201);
        assertThat(replayed(again)).isFalse();
        assertThat(count("registration")).isEqualTo(1);
    }

    @Test
    void theSameKeyOnAnotherTournamentIsNotAReplay() throws Exception {
        String winter = openTournament();
        String spring = openTournament();
        UUID key = UUID.randomUUID();
        register(winter, ann, key, "{\"displayName\":\"Ann\"}");

        HttpResponse<String> other = register(spring, ann, key, "{\"displayName\":\"Ann\"}");

        assertThat(other.statusCode()).as(other.body()).isEqualTo(422);
        assertThat(count("registration")).isEqualTo(1);
    }

    @Test
    void theSameKeyWithAnotherNameIsRefused() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();
        register(path, ann, key, "{\"displayName\":\"Ann\"}");

        HttpResponse<String> other = register(path, ann, key, "{\"displayName\":\"Annie\"}");

        assertThat(other.statusCode()).as(other.body()).isEqualTo(422);
        assertThat(other.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
    }

    @Test
    void thePlayersKeepTheirOwnKeys() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();

        HttpResponse<String> first = register(path, ann, key, "{\"displayName\":\"Ann\"}");
        HttpResponse<String> second = register(path, bob, key, "{\"displayName\":\"Bob\"}");

        assertThat(second.statusCode()).as(second.body()).isEqualTo(201);
        assertThat(replayed(second)).isFalse();
        assertThat(json(second).get("id")).isNotEqualTo(json(first).get("id"));
        assertThat(count("registration")).isEqualTo(2);
    }

    @Test
    void aReplayOfAWithdrawnRegistrationIsNotFound() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();
        JsonNode registered = json(register(path, ann, key, "{\"displayName\":\"Ann\"}"));
        send("DELETE", path + "/registrations/" + registered.get("id").asString(), ann, null, null);

        HttpResponse<String> again = register(path, ann, key, "{\"displayName\":\"Ann\"}");

        assertThat(again.statusCode()).as(again.body()).isEqualTo(404);
        assertThat(count("registration")).isZero();
    }

    @Test
    void manyRegistrationsAtTheSameTimeRegisterOnce() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();
        int callers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch ready = new CountDownLatch(callers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> calls = new ArrayList<>();
        for (int index = 0; index < callers; index++) {
            calls.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return register(path, ann, key, "{\"displayName\":\"Ann\"}");
            }));
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();

        List<HttpResponse<String>> responses = new ArrayList<>();
        for (Future<HttpResponse<String>> call : calls) {
            responses.add(call.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(responses).allSatisfy(response -> assertThat(response.statusCode()).as(response.body())
                .isEqualTo(201));
        assertThat(responses.stream().map(response -> json(response).get("id").asString()).distinct()).hasSize(1);
        assertThat(responses.stream().filter(TournamentIdempotencyFlowTest::replayed).count()).isEqualTo(callers - 1);
        assertThat(count("registration")).isEqualTo(1);
    }

    @Test
    void aManagerRegistersAPlayerAtTheDeskWithAKey() throws Exception {
        String path = openTournament();
        UUID key = UUID.randomUUID();
        String body = "{\"displayName\":\"Ann\",\"members\":[{\"playerId\":\"" + player(1).value()
                + "\",\"displayName\":\"Ann\"}]}";

        HttpResponse<String> first = register(path, manager, key, body);
        HttpResponse<String> second = register(path, manager, key, body);

        assertThat(first.statusCode()).as(first.body()).isEqualTo(201);
        assertThat(replayed(second)).isTrue();
        assertThat(json(second)).isEqualTo(json(first));
        assertThat(json(first).get("participantId").asString()).isEqualTo(player(1).value().toString());
        assertThat(count("registration")).isEqualTo(1);
    }

    @Test
    void theExpiredKeysAreRemovedByThePurge() throws Exception {
        create(manager, UUID.randomUUID(), cup("Winter cup", CHESS));
        create(manager, UUID.randomUUID(), cup("Spring cup", CHESS));
        create(manager, UUID.randomUUID(), cup("Summer cup", CHESS));
        jdbc.update("update tournament.idempotency set created_at = now() - interval '25 hours' "
                + "where fingerprint in (select fingerprint from tournament.idempotency limit 2)");

        purge.purge();

        assertThat(count("idempotency")).isEqualTo(1);
        assertThat(count("tournament")).isEqualTo(3);
    }

    @Test
    void thePurgeRunsEveryHourAfterAMinute() {
        List<FixedDelayTask> tasks = scheduler.getScheduledTasks().stream()
                .map(ScheduledTask::getTask)
                .filter(FixedDelayTask.class::isInstance)
                .map(FixedDelayTask.class::cast)
                .filter(task -> task.getRunnable().toString().equals(IdempotencyPurge.class.getName() + ".purge"))
                .toList();

        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).getIntervalDuration()).isEqualTo(Duration.ofHours(1));
        assertThat(tasks.get(0).getInitialDelayDuration()).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void creatingThroughTheUseCaseWithoutAKeyLeavesNoKey() {
        tournaments.create(MANAGER_A, new com.connectedgames.tournament.application.port.in.NewTournament(ORG_A,
                Set.of(VENUE), CHESS, "Winter cup", null,
                new com.connectedgames.tournament.domain.tournament.SingleEliminationSpec(
                        com.connectedgames.tournament.domain.tournament.Seeding.MANUAL, false),
                com.connectedgames.tournament.domain.standing.ScoringPolicy.DEFAULT, 2, null, null, null));

        assertThat(count("idempotency")).isZero();
        assertThat(count("tournament")).isEqualTo(1);
    }
}
