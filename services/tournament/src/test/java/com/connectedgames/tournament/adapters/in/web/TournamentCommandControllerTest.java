package com.connectedgames.tournament.adapters.in.web;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.draft;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.solo;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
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
import com.connectedgames.tournament.application.TournamentNotFoundException;
import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.Change;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.ManualResult;
import com.connectedgames.tournament.application.port.in.RecordResultUseCase;
import com.connectedgames.tournament.application.port.in.TournamentChanges;
import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;
import com.connectedgames.tournament.domain.tournament.UnknownRegistrationException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(TournamentCommandController.class)
@Import(SecurityConfiguration.class)
class TournamentCommandControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID PLAYER = new UUID(2, 1);
    private static final TournamentId ID = new TournamentId(new UUID(20, 1));
    private static final RegistrationId REGISTRATION = new RegistrationId(new UUID(21, 1));
    private static final TournamentMatchId MATCH = new TournamentMatchId(new UUID(22, 1));
    private static final String T = "/tournaments/" + ID.value();
    private static final String REGISTRATION_PATH = T + "/registrations/" + REGISTRATION.value();
    private static final String RESULT_PATH = T + "/matches/" + MATCH.value() + "/result";
    private static final String CONTRACT_T = "/tournaments/{tournamentId}";
    private static final String CONTRACT_REGISTRATION = CONTRACT_T + "/registrations/{registrationId}";
    private static final String CONTRACT_RESULT = CONTRACT_T + "/matches/{tournamentMatchId}/result";
    private static final Caller MANAGER = new Caller(Map.of(VENUE, ORG_A), false, new PlayerId(PLAYER));

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private ManageTournamentUseCase tournaments;
    @MockitoBean
    private ManageRegistrationsUseCase registrations;
    @MockitoBean
    private RecordResultUseCase results;

    private record Operation(String name, String method, String contractPath,
                             Supplier<MockHttpServletRequestBuilder> request) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static List<Operation> operations() {
        return List.of(
                new Operation("update", "patch", CONTRACT_T, () -> json(patch(T), "{\"name\":\"Cup\"}")),
                new Operation("delete", "delete", CONTRACT_T, () -> delete(T)),
                new Operation("publish", "post", CONTRACT_T + "/publish", () -> post(T + "/publish")),
                new Operation("start", "post", CONTRACT_T + "/start", () -> post(T + "/start")),
                new Operation("cancel", "post", CONTRACT_T + "/cancel", () -> post(T + "/cancel")),
                new Operation("seed", "patch", CONTRACT_REGISTRATION,
                        () -> json(patch(REGISTRATION_PATH), "{\"seed\":2}")),
                new Operation("withdraw", "delete", CONTRACT_REGISTRATION, () -> delete(REGISTRATION_PATH)),
                new Operation("result", "put", CONTRACT_RESULT,
                        () -> json(put(RESULT_PATH), "{\"redScore\":5,\"blueScore\":2}")));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(JwtTokens.user(PLAYER,
                List.of(JwtTokens.role("VENUE_MANAGER", VENUE.value(), ORG_A.value()))))).andReturn().getResponse();
    }

    private JsonNode problem(MockHttpServletResponse response, int status) throws Exception {
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asInt()).isEqualTo(status);
        return body;
    }

    private JsonNode ok(MockHttpServletRequestBuilder request, String method, String contractPath) throws Exception {
        MockHttpServletResponse response = send(request);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(CONTRACT.validateResponse(method, contractPath, 200, response.getContentAsString())).isEmpty();
        return JSON.readTree(response.getContentAsString());
    }

    private void badRequest(MockHttpServletRequestBuilder request) throws Exception {
        MockHttpServletResponse response = send(request);
        problem(response, 400);
        assertThat(CONTRACT.validateResponse("patch", CONTRACT_T, 400, response.getContentAsString())).isEmpty();
    }

    private TournamentChanges updated(MockHttpServletRequestBuilder request) throws Exception {
        when(tournaments.update(any(), any(), any())).thenReturn(draft(1, ORG_A, CHESS));
        ok(request, "patch", CONTRACT_T);
        ArgumentCaptor<TournamentChanges> changes = ArgumentCaptor.forClass(TournamentChanges.class);
        verify(tournaments).update(eq(MANAGER), eq(ID), changes.capture());
        return changes.getValue();
    }

    private static TournamentChanges changes(Optional<GameTypeId> game, Optional<String> name,
                                             Optional<com.connectedgames.tournament.domain.tournament.FormatSpec> format,
                                             Optional<ScoringPolicy> scoring, Optional<Integer> min,
                                             Optional<Set<VenueId>> venues, Change<String> description,
                                             Change<Integer> max,
                                             Change<Instant> startsAt, Change<Instant> closesAt) {
        return new TournamentChanges(game, name, format, scoring, min, venues, description, max, startsAt,
                closesAt);
    }

    private void everythingFailsWith(RuntimeException e) {
        doThrow(e).when(tournaments).update(any(), any(), any());
        doThrow(e).when(tournaments).delete(any(), any());
        doThrow(e).when(tournaments).publish(any(), any());
        doThrow(e).when(tournaments).start(any(), any());
        doThrow(e).when(tournaments).cancel(any(), any());
        doThrow(e).when(registrations).seed(any(), any(), any(), any());
        doThrow(e).when(registrations).withdraw(any(), any(), any());
        doThrow(e).when(results).record(any(), any(), any(), any());
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only a manager of the organization can do this"), 403),
                Arguments.of(new TournamentNotFoundException(), 404),
                Arguments.of(new UnknownRegistrationException(new RegistrationId(new UUID(21, 9))), 404),
                Arguments.of(new UnknownTournamentMatchException(new TournamentMatchId(new UUID(22, 9))), 404),
                Arguments.of(new TournamentConflictException("The registrations are not open"), 409),
                Arguments.of(new ResultNotAllowedException("A result of a match cannot be replaced"), 409),
                Arguments.of(new IllegalArgumentException("The name has from 1 to 120 characters"), 400),
                Arguments.of(new CatalogUnavailableException("The catalog does not answer http://internal:8102",
                        new RuntimeException("connection refused")), 503));
    }

    @Test
    void everyRouteNeedsAToken() throws Exception {
        for (Operation operation : operations()) {
            MockHttpServletResponse response = mvc.perform(operation.request().get()).andReturn().getResponse();

            problem(response, 401);
        }
        verifyNoInteractions(tournaments, registrations, results);
    }

    @Test
    void theCallerIsTheOneOfTheToken() throws Exception {
        when(tournaments.publish(any(), any())).thenReturn(open(1, ORG_A, CHESS));

        send(post(T + "/publish"));

        verify(tournaments).publish(MANAGER, ID);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void everyFailureHasItsStatus(RuntimeException failure, int status) throws Exception {
        everythingFailsWith(failure);

        for (Operation operation : operations()) {
            MockHttpServletResponse response = send(operation.request().get());

            problem(response, status);
            if (CONTRACT.declares(operation.method(), operation.contractPath(), status)) {
                assertThat(CONTRACT.validateResponse(operation.method(), operation.contractPath(), status,
                        response.getContentAsString())).as(operation.name()).isEmpty();
            }
        }
    }

    @Test
    void theCatalogAddressStaysInsideTheService() throws Exception {
        everythingFailsWith(new CatalogUnavailableException("The catalog does not answer http://internal:8102",
                new RuntimeException("connection refused")));

        JsonNode body = problem(send(operations().get(0).request().get()), 503);

        assertThat(body.get("detail").asString()).isEqualTo("The catalog is not available, try again later");
    }

    @Test
    void publishStartAndCancelAnswerWithTheTournament() throws Exception {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        when(tournaments.publish(any(), any())).thenReturn(open(1, ORG_A, CHESS));
        when(tournaments.start(any(), any())).thenReturn(running);
        when(tournaments.cancel(any(), any())).thenReturn(running.cancel());

        assertThat(ok(post(T + "/publish"), "post", CONTRACT_T + "/publish").get("status").asString())
                .isEqualTo("REGISTRATION_OPEN");
        assertThat(ok(post(T + "/start"), "post", CONTRACT_T + "/start").get("status").asString())
                .isEqualTo("IN_PROGRESS");
        assertThat(ok(post(T + "/cancel"), "post", CONTRACT_T + "/cancel").get("status").asString())
                .isEqualTo("CANCELLED");
        verify(tournaments).publish(MANAGER, ID);
        verify(tournaments).start(MANAGER, ID);
        verify(tournaments).cancel(MANAGER, ID);
    }

    @Test
    void aDraftIsDeletedWithNoContent() throws Exception {
        MockHttpServletResponse response = send(delete(T));

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getContentAsString()).isEmpty();
        verify(tournaments).delete(MANAGER, ID);
    }

    @Test
    void onlyWhatIsSentChanges() throws Exception {
        TournamentChanges sent = updated(json(patch(T), "{\"name\":\"New name\"}"));

        assertThat(sent).isEqualTo(changes(Optional.empty(), Optional.of("New name"), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Change.keep(), Change.keep(), Change.keep(),
                Change.keep()));
    }

    @Test
    void everyFieldCanBeChanged() throws Exception {
        UUID game = new UUID(11, 2);
        UUID venue = new UUID(12, 7);

        TournamentChanges sent = updated(json(patch(T), """
                {"venueIds":["%s","%s"],"gameTypeId":"%s","name":"New name","description":"Spring",
                 "format":{"type":"SINGLE_ELIMINATION","seeding":"MANUAL","thirdPlaceMatch":true},
                 "scoring":{"win":2,"draw":1,"loss":0.5,"tiebreakers":["WINS","SCORE_FOR"]},
                 "minParticipants":4,"maxParticipants":8,
                 "startsAt":"2026-12-10T18:00:00Z","registrationClosesAt":"2026-12-09T18:00:00Z"}
                """.formatted(venue, VENUE.value(), game)));

        assertThat(sent).isEqualTo(changes(Optional.of(new GameTypeId(game)), Optional.of("New name"),
                Optional.of(new SingleEliminationSpec(Seeding.MANUAL, true)),
                Optional.of(new ScoringPolicy(new BigDecimal("2"), BigDecimal.ONE, new BigDecimal("0.5"),
                        List.of(Tiebreaker.WINS, Tiebreaker.SCORE_FOR))),
                Optional.of(4), Optional.of(Set.of(new VenueId(venue), VENUE)), Change.to("Spring"), Change.to(8),
                Change.to(Instant.parse("2026-12-10T18:00:00Z")),
                Change.to(Instant.parse("2026-12-09T18:00:00Z"))));
    }

    @Test
    void nullClearsWhatCanBeCleared() throws Exception {
        TournamentChanges sent = updated(json(patch(T), """
                {"description":null,"maxParticipants":null,"startsAt":null,
                 "registrationClosesAt":null}"""));

        assertThat(sent).isEqualTo(changes(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Change.clear(), Change.clear(), Change.clear(), Change.clear()));
    }

    @Test
    void whatIsNotSentInAFormatOrAScoringIsTheDefault() throws Exception {
        TournamentChanges sent = updated(json(patch(T),
                "{\"format\":{\"type\":\"SINGLE_ELIMINATION\"},\"scoring\":{}}"));

        assertThat(sent.format()).contains(new SingleEliminationSpec(Seeding.RANDOM, false));
        assertThat(sent.scoring()).contains(ScoringPolicy.DEFAULT);
    }

    @Test
    void aScoringKeepsTheDefaultOfWhatIsMissing() throws Exception {
        TournamentChanges sent = updated(json(patch(T), "{\"scoring\":{\"win\":2}}"));

        assertThat(sent.scoring()).contains(new ScoringPolicy(new BigDecimal("2"), ScoringPolicy.DEFAULT.draw(),
                ScoringPolicy.DEFAULT.loss(), ScoringPolicy.DEFAULT.tiebreakers()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"gameTypeId\":null}", "{\"name\":null}", "{\"format\":null}", "{\"scoring\":null}",
            "{\"minParticipants\":null}", "{\"gameTypeId\":null,\"description\":\"x\"}",
            "{\"name\":null,\"description\":\"x\"}", "{\"format\":null,\"description\":\"x\"}",
            "{\"scoring\":null,\"description\":\"x\"}", "{\"minParticipants\":null,\"description\":\"x\"}",
            "{\"venueIds\":null}", "{\"venueIds\":[]}", "{\"venueIds\":[null]}"})
    void nullIsRefusedWhereTheContractHasNoNull(String body) throws Exception {
        badRequest(json(patch(T), body));

        verifyNoInteractions(tournaments);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"unknown\":1}", "[]", "\"name\"", "5", "null", "{\"name\":", "",
            "{\"name\":{}}", "{\"venueIds\":[\"abc\"]}", "{\"venueIds\":\"abc\"}", "{\"gameTypeId\":\"abc\"}", "{\"startsAt\":\"tomorrow\"}",
            "{\"minParticipants\":\"many\"}", "{\"maxParticipants\":1.5}",
            "{\"format\":{}}", "{\"format\":\"SINGLE_ELIMINATION\"}",
            "{\"format\":{\"type\":\"SWISS\",\"rounds\":3}}",
            "{\"format\":{\"type\":\"SINGLE_ELIMINATION\",\"seeding\":\"SOMETIMES\"}}",
            "{\"scoring\":{\"tiebreakers\":[\"LUCK\"]}}", "{\"scoring\":{\"win\":\"a lot\"}}",
            "{\"scoring\":{\"win\":-1}}", "{\"scoring\":{\"tiebreakers\":[\"WINS\",\"WINS\"]}}"})
    void aBodyThatIsNotValidIsABadRequest(String body) throws Exception {
        badRequest(json(patch(T), body));

        verifyNoInteractions(tournaments);
    }

    @Test
    void aSeedIsSetOrCleared() throws Exception {
        when(registrations.seed(any(), any(), any(), any())).thenReturn(solo(1).withSeed(3), solo(1));

        JsonNode set = ok(json(patch(REGISTRATION_PATH), "{\"seed\":3}"), "patch", CONTRACT_REGISTRATION);
        JsonNode cleared = ok(json(patch(REGISTRATION_PATH), "{\"seed\":null}"), "patch", CONTRACT_REGISTRATION);

        assertThat(set.get("seed").asInt()).isEqualTo(3);
        assertThat(set.get("tournamentId").asString()).isEqualTo(ID.value().toString());
        assertThat(cleared.has("seed")).isFalse();
        verify(registrations).seed(MANAGER, ID, REGISTRATION, 3);
        verify(registrations).seed(MANAGER, ID, REGISTRATION, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"rank\":1}", "[]", "5", "{\"seed\":\"3\"}", "{\"seed\":1.5}",
            "{\"seed\":99999999999}", "{\"seed\":true}", "{\"seed\":", ""})
    void aSeedThatIsNotAnIntegerIsABadRequest(String body) throws Exception {
        problem(send(json(patch(REGISTRATION_PATH), body)), 400);

        verifyNoInteractions(registrations);
    }

    @Test
    void aParticipantWithdrawsWithNoContent() throws Exception {
        MockHttpServletResponse response = send(delete(REGISTRATION_PATH));

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getContentAsString()).isEmpty();
        verify(registrations).withdraw(MANAGER, ID, REGISTRATION);
    }

    @Test
    void aResultIsRecorded() throws Exception {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        TournamentMatch first = running.bracket().matches().get(0);
        TournamentMatch played = first.withOutcome(
                new Outcome(Side.RED, 5, 2, ResultSource.MANUAL, null, NOW.plusSeconds(60)));
        when(results.record(any(), any(), any(), any())).thenReturn(played);

        JsonNode body = ok(json(put(RESULT_PATH), "{\"winnerSide\":\"RED\",\"redScore\":5,\"blueScore\":2}"),
                "put", CONTRACT_RESULT);

        assertThat(body.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(body.get("result").get("source").asString()).isEqualTo("MANUAL");
        assertThat(body.get("tournamentId").asString()).isEqualTo(ID.value().toString());
        verify(results).record(MANAGER, ID, MATCH, new ManualResult(Side.RED, 5, 2));
    }

    @Test
    void aDrawHasNoWinner() throws Exception {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        when(results.record(any(), any(), any(), any())).thenReturn(running.bracket().matches().get(0));

        ok(json(put(RESULT_PATH), "{\"redScore\":3,\"blueScore\":3}"), "put", CONTRACT_RESULT);

        verify(results).record(MANAGER, ID, MATCH, new ManualResult(null, 3, 3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"redScore\":1}", "{\"blueScore\":1}", "{\"redScore\":\"many\",\"blueScore\":1}", "{\"redScore\":1.5,\"blueScore\":0}",
            "{\"winnerSide\":\"GREEN\",\"redScore\":1,\"blueScore\":0}", "[]", "5", "{\"redScore\":", ""})
    void aResultThatIsNotValidIsABadRequest(String body) throws Exception {
        MockHttpServletResponse response = send(json(put(RESULT_PATH), body));

        problem(response, 400);
        assertThat(CONTRACT.validateResponse("put", CONTRACT_RESULT, 400, response.getContentAsString())).isEmpty();
        verifyNoInteractions(results);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/tournaments/abc", "/tournaments/abc/publish", "/tournaments/abc/start",
            "/tournaments/abc/cancel", "/tournaments/00000000-0000-0014-0000-000000000001/registrations/abc",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches/abc/result"})
    void anIdThatIsNotAUuidIsABadRequest(String path) throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(post(path), delete(path),
                json(patch(path), "{\"name\":\"x\",\"seed\":1}"),
                json(put(path), "{\"redScore\":1,\"blueScore\":0}"))) {
            MockHttpServletResponse response = send(request);

            assertThat(response.getStatus()).isIn(400, 405);
        }
        verifyNoInteractions(tournaments, registrations, results);
    }

    @Test
    void aTournamentThatCannotBeSeenIsNotFoundWhenItIsChanged() throws Exception {
        when(tournaments.update(any(), any(), any())).thenThrow(new TournamentNotFoundException());

        JsonNode body = problem(send(json(patch(T), "{\"name\":\"x\"}")), 404);

        assertThat(body.get("detail").asString()).isEqualTo("Tournament not found");
    }

    @Test
    void theManagerRoleOfAnotherVenueIsNotMine() throws Exception {
        when(tournaments.publish(any(), any())).thenReturn(open(1, ORG_B, CHESS));

        mvc.perform(post(T + "/publish").with(JwtTokens.user(PLAYER,
                List.of(JwtTokens.role("VENUE_MANAGER", VENUE_B.value(), ORG_B.value()))))).andReturn();

        verify(tournaments).publish(new Caller(Map.of(VENUE_B, ORG_B), false, new PlayerId(PLAYER)), ID);
    }

    @Test
    void theFormatCanBecomeARoundRobin() throws Exception {
        TournamentChanges changes = updated(json(patch(T), "{\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":2}}"));

        assertThat(changes.format()).contains(new RoundRobinSpec(2));
    }

    @Test
    void aRoundRobinInAnUpdateHasOneLegByDefault() throws Exception {
        TournamentChanges changes = updated(json(patch(T), "{\"format\":{\"type\":\"ROUND_ROBIN\"}}"));

        assertThat(changes.format()).contains(new RoundRobinSpec(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "3", "-1", "1.5", "\"two\""})
    void theLegsOfAnUpdateAreOneOrTwo(String legs) throws Exception {
        badRequest(json(patch(T), "{\"format\":{\"type\":\"ROUND_ROBIN\",\"legs\":" + legs + "}}"));

        verifyNoInteractions(tournaments);
    }

    @Test
    void aFormatThatIsNotSupportedIsABadRequest() throws Exception {
        badRequest(json(patch(T), "{\"format\":{\"type\":\"SWISS\",\"rounds\":4}}"));

        verifyNoInteractions(tournaments);
    }
}
