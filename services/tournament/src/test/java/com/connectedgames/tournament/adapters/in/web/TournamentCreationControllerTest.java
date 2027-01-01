package com.connectedgames.tournament.adapters.in.web;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.draft;
import static com.connectedgames.tournament.application.AppFixtures.roundRobin;
import static com.connectedgames.tournament.application.AppFixtures.solo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.connectedgames.tournament.application.ForbiddenException;
import com.connectedgames.tournament.application.IdempotencyKeyReusedException;
import com.connectedgames.tournament.application.TournamentNotFoundException;
import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.Created;
import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(TournamentCommandController.class)
@Import(SecurityConfiguration.class)
class TournamentCreationControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID SUBJECT = new UUID(1, 1);
    private static final UUID PLAYER = new UUID(2, 1);
    private static final UUID KEY = new UUID(5, 1);
    private static final TournamentId ID = new TournamentId(new UUID(20, 1));
    private static final String T = "/tournaments";
    private static final String REGISTRATIONS = T + "/" + ID.value() + "/registrations";
    private static final String CONTRACT_REGISTRATIONS = "/tournaments/{tournamentId}/registrations";
    private static final Caller MANAGER = new Caller(Map.of(VENUE, ORG_A), false, new PlayerId(PLAYER));
    private static final String MINIMAL = "{\"organizationId\":\"" + ORG_A.value() + "\",\"venueIds\":[\""
            + VENUE.value() + "\"],\"gameTypeId\":\""
            + CHESS.value() + "\",\"name\":\"Winter cup\",\"format\":{\"type\":\"SINGLE_ELIMINATION\"}}";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private ManageTournamentUseCase tournaments;
    @MockitoBean
    private ManageRegistrationsUseCase registrations;
    @MockitoBean
    private RecordResultUseCase results;

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(JwtTokens.user(SUBJECT, PLAYER,
                List.of(JwtTokens.role("VENUE_MANAGER", VENUE.value(), ORG_A.value()))))).andReturn().getResponse();
    }

    private static MockHttpServletRequestBuilder create(String body) {
        return create(body, KEY);
    }

    private static MockHttpServletRequestBuilder create(String body, UUID key) {
        return post(T).header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder register(String body) {
        return register(body, KEY);
    }

    private static MockHttpServletRequestBuilder register(String body, UUID key) {
        return post(REGISTRATIONS).header("Idempotency-Key", key.toString()).contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder registerWithoutKey(String body) {
        return post(REGISTRATIONS).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private JsonNode problem(MockHttpServletResponse response, int status) throws Exception {
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asInt()).isEqualTo(status);
        return body;
    }

    private void created(Tournament tournament, boolean replayed) {
        when(tournaments.create(any(), any(), any())).thenReturn(new Created<>(tournament, replayed));
    }

    private NewTournament requested() throws Exception {
        created(draft(1, ORG_A, CHESS), false);
        MockHttpServletResponse response = send(create(MINIMAL));
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        ArgumentCaptor<NewTournament> request = ArgumentCaptor.forClass(NewTournament.class);
        verify(tournaments).create(any(), request.capture(), any());
        return request.getValue();
    }

    private Idempotency idempotencyOf(MockHttpServletRequestBuilder request) throws Exception {
        created(draft(1, ORG_A, CHESS), false);
        send(request);
        ArgumentCaptor<Idempotency> idempotency = ArgumentCaptor.forClass(Idempotency.class);
        verify(tournaments, atLeastOnce()).create(any(), any(), idempotency.capture());
        return idempotency.getValue();
    }

    @Test
    void theContractRequiresTheKeyToCreateAndLeavesItOptionalToRegister() {
        assertThat(CONTRACT.headerRequired("post", "/tournaments", "Idempotency-Key")).contains(true);
        assertThat(CONTRACT.headerRequired("post", CONTRACT_REGISTRATIONS, "Idempotency-Key")).contains(false);
    }

    @Test
    void theContractDeclaresTheReplayHeaderOnBothCreations() {
        assertThat(CONTRACT.declaresResponseHeader("post", "/tournaments", 201, "Idempotent-Replayed")).isTrue();
        assertThat(CONTRACT.declaresResponseHeader("post", CONTRACT_REGISTRATIONS, 201, "Idempotent-Replayed"))
                .isTrue();
    }

    @Test
    void createsTheTournamentAndAnswers201() throws Exception {
        created(draft(1, ORG_A, CHESS), false);

        MockHttpServletResponse response = send(create(MINIMAL));

        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(CONTRACT.validateResponse("post", "/tournaments", 201, response.getContentAsString())).isEmpty();
        assertThat(JSON.readTree(response.getContentAsString()).get("status").asString()).isEqualTo("DRAFT");
        assertThat(response.getHeader("Idempotent-Replayed")).isNull();
    }

    @Test
    void aReplayAnswers201WithTheReplayedHeader() throws Exception {
        created(draft(1, ORG_A, CHESS), true);

        MockHttpServletResponse response = send(create(MINIMAL));

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getHeader("Idempotent-Replayed")).isEqualTo("true");
        assertThat(CONTRACT.validateResponse("post", "/tournaments", 201, response.getContentAsString())).isEmpty();
    }

    @Test
    void theCallerAndTheKeyGoToTheUseCase() throws Exception {
        Idempotency idempotency = idempotencyOf(create(MINIMAL));

        verify(tournaments).create(eq(MANAGER), any(), any());
        assertThat(idempotency.subject()).isEqualTo(SUBJECT.toString());
        assertThat(idempotency.key()).isEqualTo(KEY);
        assertThat(idempotency.fingerprint()).isNotBlank();
    }

    @Test
    void theRequestedFieldsAreMapped() throws Exception {
        created(draft(1, ORG_A, CHESS), false);
        UUID game = new UUID(11, 5);
        String body = "{\"organizationId\":\"" + ORG_A.value() + "\",\"venueIds\":[\"" + VENUE.value()
                + "\",\"" + VENUE_A2.value() + "\",\"" + VENUE.value() + "\"],\"gameTypeId\":\"" + game + "\",\"name\":\"Cup\",\"description\":\"Fall\","
                + "\"format\":{\"type\":\"SINGLE_ELIMINATION\",\"seeding\":\"MANUAL\",\"thirdPlaceMatch\":true},"
                + "\"scoring\":{\"win\":2,\"draw\":1,\"loss\":0,\"tiebreakers\":[\"WINS\",\"SCORE_FOR\"]},"
                + "\"minParticipants\":4,\"maxParticipants\":16,\"startsAt\":\"2026-12-20T10:00:00Z\","
                + "\"registrationClosesAt\":\"2026-12-18T10:00:00Z\"}";

        send(create(body));

        ArgumentCaptor<NewTournament> request = ArgumentCaptor.forClass(NewTournament.class);
        verify(tournaments).create(any(), request.capture(), any());
        assertThat(request.getValue()).isEqualTo(new NewTournament(ORG_A, Set.of(VENUE, VENUE_A2), new GameTypeId(game), "Cup",
                "Fall",
                new SingleEliminationSpec(Seeding.MANUAL, true),
                new ScoringPolicy(BigDecimal.valueOf(2), BigDecimal.ONE, BigDecimal.ZERO,
                        List.of(Tiebreaker.WINS, Tiebreaker.SCORE_FOR)),
                4, 16, Instant.parse("2026-12-20T10:00:00Z"), Instant.parse("2026-12-18T10:00:00Z")));
    }

    @Test
    void aRoundRobinIsMapped() throws Exception {
        created(draft(1, ORG_A, CHESS), false);

        send(create(MINIMAL.replace("{\"type\":\"SINGLE_ELIMINATION\"}", "{\"type\":\"ROUND_ROBIN\",\"legs\":2}")));

        ArgumentCaptor<NewTournament> request = ArgumentCaptor.forClass(NewTournament.class);
        verify(tournaments).create(any(), request.capture(), any());
        assertThat(request.getValue().format()).isEqualTo(new RoundRobinSpec(2));
    }

    @Test
    void aRoundRobinHasOneLegByDefault() throws Exception {
        created(draft(1, ORG_A, CHESS), false);

        send(create(MINIMAL.replace("SINGLE_ELIMINATION", "ROUND_ROBIN")));

        ArgumentCaptor<NewTournament> request = ArgumentCaptor.forClass(NewTournament.class);
        verify(tournaments).create(any(), request.capture(), any());
        assertThat(request.getValue().format()).isEqualTo(new RoundRobinSpec(1));
    }

    @Test
    void aRoundRobinIsAnsweredWithItsLegsAndNothingOfTheElimination() throws Exception {
        created(roundRobin(1, ORG_A, CHESS, 2), false);

        MockHttpServletResponse response = send(create(MINIMAL));

        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        assertThat(CONTRACT.validateResponse("post", "/tournaments", 201, response.getContentAsString())).isEmpty();
        JsonNode format = JSON.readTree(response.getContentAsString()).get("format");
        assertThat(Set.copyOf(format.propertyNames())).containsExactlyInAnyOrder("type", "legs");
        assertThat(format.get("type").asString()).isEqualTo("ROUND_ROBIN");
        assertThat(format.get("legs").asInt()).isEqualTo(2);
    }

    @Test
    void whatIsNotSentTakesTheDefaults() throws Exception {
        NewTournament request = requested();

        assertThat(request).isEqualTo(new NewTournament(ORG_A, Set.of(VENUE), CHESS, "Winter cup", null,
                new SingleEliminationSpec(Seeding.RANDOM, false), ScoringPolicy.DEFAULT, 2, null, null, null));
    }

    @Test
    void anOffsetDateIsTheSameInstant() throws Exception {
        created(draft(1, ORG_A, CHESS), false);
        String body = MINIMAL.replace("\"name\"", "\"startsAt\":\"2026-12-20T12:00:00+02:00\",\"name\"");

        send(create(body));

        ArgumentCaptor<NewTournament> request = ArgumentCaptor.forClass(NewTournament.class);
        verify(tournaments).create(any(), request.capture(), any());
        assertThat(request.getValue().startsAt()).isEqualTo(Instant.parse("2026-12-20T10:00:00Z"));
    }

    @Test
    void theKeyIsRequired() throws Exception {
        MockHttpServletResponse response = send(post(T).contentType(MediaType.APPLICATION_JSON).content(MINIMAL));

        problem(response, 400);
        assertThat(CONTRACT.validateResponse("post", "/tournaments", 400, response.getContentAsString())).isEmpty();
        verifyNoInteractions(tournaments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "", "123", "00000000-0000-0000"})
    void theKeyMustBeAUuid(String key) throws Exception {
        MockHttpServletResponse response = send(post(T).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(MINIMAL));

        problem(response, 400);
        verifyNoInteractions(tournaments);
    }

    static Stream<String> invalidBodies() {
        String org = "\"organizationId\":\"" + ORG_A.value() + "\"";
        String venues = "\"venueIds\":[\"" + VENUE.value() + "\"]";
        String game = "\"gameTypeId\":\"" + CHESS.value() + "\"";
        String name = "\"name\":\"Cup\"";
        String format = "\"format\":{\"type\":\"SINGLE_ELIMINATION\"}";
        return Stream.of(
                "{}",
                "{" + String.join(",", venues, game, name, format) + "}",
                "{" + String.join(",", org, venues, name, format) + "}",
                "{" + String.join(",", org, venues, game, format) + "}",
                "{" + String.join(",", org, venues, game, name) + "}",
                "{\"organizationId\":null," + String.join(",", venues, game, name, format) + "}",
                "{" + String.join(",", org, venues, game, "\"name\":null", format) + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":null") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"SWISS\"}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"SWISS\",\"rounds\":4}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":0}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":3}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":-1}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":1.5}") + "}",
                "{" + String.join(",", org, venues, game, name, "\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":\"two\"}") + "}",
                "{\"organizationId\":\"x\"," + String.join(",", venues, game, name, format) + "}",
                "{" + String.join(",", org, venues, game, name, format, "\"minParticipants\":1.5") + "}",
                "{" + String.join(",", org, venues, game, name, format, "\"startsAt\":\"tomorrow\"") + "}",
                "{" + String.join(",", org, venues, game, name, format, "\"scoring\":{\"win\":\"many\"}") + "}",
                "{" + String.join(",", org, game, name, format) + "}",
                "{" + String.join(",", org, "\"venueIds\":null", game, name, format) + "}",
                "{" + String.join(",", org, "\"venueIds\":[]", game, name, format) + "}",
                "{" + String.join(",", org, "\"venueIds\":[null]", game, name, format) + "}",
                "{" + String.join(",", org, "\"venueIds\":[\"x\"]", game, name, format) + "}",
                "{" + String.join(",", org, "\"venueIds\":\"" + VENUE.value() + "\"", game, name, format) + "}",
                "[]",
                "\"text\"",
                "{");
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void aBodyThatIsNotValidIsA400(String body) throws Exception {
        MockHttpServletResponse response = send(create(body));

        problem(response, 400);
        assertThat(CONTRACT.validateResponse("post", "/tournaments", 400, response.getContentAsString())).isEmpty();
        verifyNoInteractions(tournaments);
    }

    static Stream<Arguments> creationFailures() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only a manager of the organization can create its tournaments"),
                        403),
                Arguments.of(new TournamentNotFoundException(), 404),
                Arguments.of(new IdempotencyKeyReusedException(), 422),
                Arguments.of(new IllegalArgumentException("The game type does not exist"), 400),
                Arguments.of(new CatalogUnavailableException("The catalog does not answer http://internal:8102",
                        new RuntimeException("connection refused")), 503));
    }

    @ParameterizedTest
    @MethodSource("creationFailures")
    void creationFailuresAreProblemsOfTheContract(RuntimeException failure, int status) throws Exception {
        doThrow(failure).when(tournaments).create(any(), any(), any());

        MockHttpServletResponse response = send(create(MINIMAL));

        problem(response, status);
        assertThat(CONTRACT.declares("post", "/tournaments", status)).isTrue();
        assertThat(CONTRACT.validateResponse("post", "/tournaments", status, response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void theRefusalOfAReusedKeyTellsWhy() throws Exception {
        doThrow(new IdempotencyKeyReusedException()).when(tournaments).create(any(), any(), any());

        JsonNode body = problem(send(create(MINIMAL)), 422);

        assertThat(body.get("detail").asString()).isEqualTo("The idempotency-key was already used with a different request");
    }

    @Test
    void theSameBodyHasTheSameFingerprintWhateverTheKeyOrderAndTheSpaces() throws Exception {
        String reordered = "{ \"format\" : {\"type\":\"SINGLE_ELIMINATION\"}, \"name\":\"Winter cup\",\n"
                + "\"gameTypeId\":\"" + CHESS.value() + "\", \"venueIds\" : [ \"" + VENUE.value() + "\" ],"
                + " \"organizationId\":\"" + ORG_A.value() + "\" }";
        Idempotency first = idempotencyOf(create(MINIMAL));
        Idempotency second = idempotencyOf(create(reordered, new UUID(5, 2)));

        assertThat(second.key()).isNotEqualTo(first.key());
        assertThat(second.fingerprint()).isEqualTo(first.fingerprint());
    }

    @Test
    void anotherBodyHasAnotherFingerprint() throws Exception {
        Idempotency first = idempotencyOf(create(MINIMAL));
        Idempotency second = idempotencyOf(create(MINIMAL.replace("Winter cup", "Spring cup")));

        assertThat(second.fingerprint()).isNotEqualTo(first.fingerprint());
    }

    @Test
    void aDefaultSpelledOutHasTheFingerprintOfThePlainBodyOnlyIfItIsTheSameRequest() throws Exception {
        Idempotency plain = idempotencyOf(create(MINIMAL));
        Idempotency spelled = idempotencyOf(create(MINIMAL.replace("\"name\"", "\"minParticipants\":2,\"name\"")));

        assertThat(spelled.fingerprint()).isNotEqualTo(plain.fingerprint());
    }

    @Test
    void theFingerprintDependsOnTheOperationAndOnTheTournament() {
        Object body = new TournamentRequests.RegistrationRequest("Ann", null);
        UUID other = new UUID(20, 2);

        String register = TournamentRequests.fingerprint(JSON, "registerParticipant", ID.value(), body);

        assertThat(TournamentRequests.fingerprint(JSON, "registerParticipant", ID.value(), body)).isEqualTo(register);
        assertThat(TournamentRequests.fingerprint(JSON, "createTournament", ID.value(), body)).isNotEqualTo(register);
        assertThat(TournamentRequests.fingerprint(JSON, "registerParticipant", other, body)).isNotEqualTo(register);
        assertThat(TournamentRequests.fingerprint(JSON, "registerParticipant", null, body)).isNotEqualTo(register);
        assertThat(register).matches("[0-9a-f]{64}");
    }

    private Registration registered() {
        return solo(1);
    }

    private void registered(boolean replayed) {
        when(registrations.register(any(), any(), any(), any())).thenReturn(new Created<>(registered(), replayed));
    }

    @Test
    void registersWithAKeyAndAnswers201() throws Exception {
        registered(false);

        MockHttpServletResponse response = send(register("{\"displayName\":\"Player 1\"}"));

        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Idempotent-Replayed")).isNull();
        assertThat(CONTRACT.validateResponse("post", CONTRACT_REGISTRATIONS, 201, response.getContentAsString()))
                .isEmpty();
        assertThat(JSON.readTree(response.getContentAsString()).get("tournamentId").asString())
                .isEqualTo(ID.value().toString());
        verify(registrations, never()).register(any(), any(), any());
    }

    @Test
    void aRegistrationReplayCarriesTheReplayedHeader() throws Exception {
        registered(true);

        MockHttpServletResponse response = send(register("{\"displayName\":\"Player 1\"}"));

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getHeader("Idempotent-Replayed")).isEqualTo("true");
    }

    @Test
    void theCallerTheTournamentAndTheKeyGoToTheUseCase() throws Exception {
        registered(false);

        send(register("{\"displayName\":\"Player 1\"}"));

        ArgumentCaptor<Idempotency> idempotency = ArgumentCaptor.forClass(Idempotency.class);
        verify(registrations).register(eq(MANAGER), eq(ID), eq(new NewRegistration("Player 1", null)),
                idempotency.capture());
        assertThat(idempotency.getValue().subject()).isEqualTo(SUBJECT.toString());
        assertThat(idempotency.getValue().key()).isEqualTo(KEY);
    }

    @Test
    void withoutAKeyTheRegistrationIsNotRepeatable() throws Exception {
        when(registrations.register(any(), any(), any())).thenReturn(registered());

        MockHttpServletResponse response = send(registerWithoutKey("{\"displayName\":\"Player 1\"}"));

        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(201);
        assertThat(response.getHeader("Idempotent-Replayed")).isNull();
        assertThat(CONTRACT.validateResponse("post", CONTRACT_REGISTRATIONS, 201, response.getContentAsString()))
                .isEmpty();
        verify(registrations).register(eq(MANAGER), eq(ID), eq(new NewRegistration("Player 1", null)));
        verify(registrations, never()).register(any(), any(), any(), any());
    }

    @Test
    void aSquadIsRegisteredWithItsMembers() throws Exception {
        registered(false);
        UUID first = new UUID(2, 1);
        UUID second = new UUID(2, 2);

        send(register("{\"displayName\":\"Red wolves\",\"members\":[{\"playerId\":\"" + first
                + "\",\"displayName\":\"Ann\"},{\"playerId\":\"" + second + "\",\"displayName\":\"Bob\"}]}"));

        verify(registrations).register(eq(MANAGER), eq(ID),
                eq(new NewRegistration("Red wolves", List.of(new Member(new PlayerId(first), "Ann"),
                        new Member(new PlayerId(second), "Bob")))), any());
    }

    static Stream<String> invalidRegistrations() {
        String player = "{\"playerId\":\"" + new UUID(2, 1) + "\",\"displayName\":\"Ann\"}";
        return Stream.of(
                "{}",
                "{\"displayName\":null}",
                "{\"displayName\":\"Ann\",\"members\":[]}",
                "{\"displayName\":\"Ann\",\"members\":[null]}",
                "{\"displayName\":\"Ann\",\"members\":[" + player + ",null]}",
                "{\"displayName\":\"Ann\",\"members\":[{\"displayName\":\"Ann\"}]}",
                "{\"displayName\":\"Ann\",\"members\":[{\"playerId\":\"" + new UUID(2, 1) + "\"}]}",
                "{\"displayName\":\"Ann\",\"members\":[{\"playerId\":\"x\",\"displayName\":\"Ann\"}]}",
                "{\"displayName\":\"Ann\",\"members\":\"Ann\"}",
                "[]",
                "{");
    }

    @ParameterizedTest
    @MethodSource("invalidRegistrations")
    void aRegistrationThatIsNotValidIsA400(String body) throws Exception {
        MockHttpServletResponse response = send(register(body));

        problem(response, 400);
        assertThat(CONTRACT.validateResponse("post", CONTRACT_REGISTRATIONS, 400, response.getContentAsString()))
                .isEmpty();
        verifyNoInteractions(registrations);
    }

    @Test
    void aMalformedKeyOnARegistrationIsA400() throws Exception {
        MockHttpServletResponse response = send(post(REGISTRATIONS).header("Idempotency-Key", "not-a-uuid")
                .contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Ann\"}"));

        problem(response, 400);
        verifyNoInteractions(registrations);
    }

    static Stream<Arguments> registrationFailures() {
        return Stream.of(
                Arguments.of(new TournamentNotFoundException(), 404),
                Arguments.of(new ForbiddenException("A player can register only itself"), 403),
                Arguments.of(new TournamentConflictException("The tournament is full"), 409),
                Arguments.of(new IdempotencyKeyReusedException(), 422),
                Arguments.of(new IllegalArgumentException("A squad needs its members"), 400));
    }

    @ParameterizedTest
    @MethodSource("registrationFailures")
    void registrationFailuresAreProblemsOfTheContract(RuntimeException failure, int status) throws Exception {
        doThrow(failure).when(registrations).register(any(), any(), any(), any());
        doThrow(failure).when(registrations).register(any(), any(), any());

        MockHttpServletResponse withKey = send(register("{\"displayName\":\"Ann\"}"));
        MockHttpServletResponse withoutKey = send(registerWithoutKey("{\"displayName\":\"Ann\"}"));

        for (MockHttpServletResponse response : List.of(withKey, withoutKey)) {
            problem(response, status);
            assertThat(CONTRACT.declares("post", CONTRACT_REGISTRATIONS, status)).isTrue();
            assertThat(CONTRACT.validateResponse("post", CONTRACT_REGISTRATIONS, status,
                    response.getContentAsString())).isEmpty();
        }
    }

    @Test
    void theRegistrationFingerprintIsTheSameForTheSameTournamentAndBody() throws Exception {
        registered(false);
        send(register("{\"displayName\":\"Ann\"}"));
        send(register("{ \"displayName\" : \"Ann\" }", new UUID(5, 2)));
        send(register("{\"displayName\":\"Bob\"}", new UUID(5, 3)));

        ArgumentCaptor<Idempotency> idempotency = ArgumentCaptor.forClass(Idempotency.class);
        verify(registrations, times(3)).register(any(), any(), any(), idempotency.capture());
        List<Idempotency> calls = idempotency.getAllValues();
        assertThat(calls.get(1).fingerprint()).isEqualTo(calls.get(0).fingerprint());
        assertThat(calls.get(2).fingerprint()).isNotEqualTo(calls.get(0).fingerprint());
    }
}
