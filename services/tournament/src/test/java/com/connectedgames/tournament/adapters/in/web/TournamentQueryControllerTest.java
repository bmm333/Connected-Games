package com.connectedgames.tournament.adapters.in.web;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.FOOSBALL;
import static com.connectedgames.tournament.application.AppFixtures.NOW;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_A2;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.draft;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.solo;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.connectedgames.tournament.application.ForbiddenException;
import com.connectedgames.tournament.application.TournamentNotFoundException;
import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.MatchFilter;
import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.in.QueryTournamentsUseCase;
import com.connectedgames.tournament.application.port.in.TournamentFilter;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.ResultSource;
import com.connectedgames.tournament.domain.Side;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.Outcome;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.match.TournamentMatchStatus;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.standing.Tiebreaker;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentSetup;
import com.connectedgames.tournament.domain.tournament.TournamentStatus;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(TournamentQueryController.class)
@Import(SecurityConfiguration.class)
class TournamentQueryControllerTest {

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

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(JwtTokens.player(PLAYER))).andReturn().getResponse();
    }

    private JsonNode ok(String url, String contractPath) throws Exception {
        MockHttpServletResponse response = call(get(url));
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(CONTRACT.validateResponse("get", contractPath, 200, response.getContentAsString())).isEmpty();
        return JSON.readTree(response.getContentAsString());
    }

    private JsonNode problem(MockHttpServletResponse response, int status) throws Exception {
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("status").asInt()).isEqualTo(status);
        assertThat(body.get("title").asString()).isNotBlank();
        return body;
    }

    private static Set<String> names(JsonNode node) {
        return Set.copyOf(node.propertyNames());
    }

    private Caller callerOf(org.springframework.test.web.servlet.request.RequestPostProcessor token) throws Exception {
        when(queries.get(any(), any())).thenReturn(draft(1, ORG_A, CHESS));
        assertThat(mvc.perform(get(BASE).with(token)).andReturn().getResponse().getStatus()).isEqualTo(200);
        ArgumentCaptor<Caller> caller = ArgumentCaptor.forClass(Caller.class);
        verify(queries).get(caller.capture(), any());
        return caller.getValue();
    }

    private static Tournament inProgress() {
        TournamentSetup setup = new TournamentSetup(CHESS, 1, new SingleEliminationSpec(Seeding.MANUAL, true),
                new ScoringPolicy(new BigDecimal("2.5"), BigDecimal.ONE, BigDecimal.ZERO,
                        List.of(Tiebreaker.WINS, Tiebreaker.SCORE_FOR)));
        TournamentDetails details = new TournamentDetails("Winter cup", "Fall classic", Set.of(VENUE_A2, VENUE),
                Instant.parse("2026-12-10T18:00:00Z"), Instant.parse("2026-12-09T18:00:00Z"), 3, 16);
        Tournament open = Tournament.draft(ID, ORG_A, details, setup, NOW).publish();
        return started(withPlayers(open, 1, 2, 3, 4), 100);
    }

    private static List<TournamentMatch> firstRound(Tournament tournament) {
        return tournament.bracket().matches().stream().filter(match -> match.round() == 1).toList();
    }

    private static Outcome fromMatch(Side winner) {
        return new Outcome(winner, 7, 3, ResultSource.MATCH, new MatchId(new UUID(30, 1)), NOW.plusSeconds(60));
    }

    private static Outcome byHand(Side winner) {
        return new Outcome(winner, 1, 0, ResultSource.MANUAL, null, NOW.plusSeconds(90));
    }

    private static RejectedResult fromAnotherTable() {
        return new RejectedResult(new MatchId(new UUID(31, 1)), new TournamentMatchId(new UUID(22, 100)),
                RejectionReason.OTHER_TABLE, VENUE_A2, TABLE_A2, CHESS, Side.RED, new ParticipantId("ada"),
                new ParticipantId("bob"), 5, 3, NOW.plusSeconds(100), NOW.plusSeconds(101));
    }

    private static RejectedResult withoutTable() {
        return new RejectedResult(new MatchId(new UUID(31, 2)), new TournamentMatchId(new UUID(22, 101)),
                RejectionReason.NOT_ON_A_TABLE, null, null, null, null, null, null, 4, 4, NOW.plusSeconds(200),
                NOW.plusSeconds(201));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/{id}", "/{id}/registrations", "/{id}/matches", "/{id}/matches/{id}",
            "/{id}/standings", "/{id}/rejected-results"})
    void everyRouteNeedsAToken(String suffix) throws Exception {
        String url = "/tournaments" + suffix.replace("{id}", ID.value().toString());

        MockHttpServletResponse response = mvc.perform(get(url)).andReturn().getResponse();

        problem(response, 401);
        assertThat(response.getHeader("WWW-Authenticate")).startsWith("Bearer");
        verifyNoInteractions(queries);
    }

    @Test
    void aTokenThatCannotBeReadIsRefused() throws Exception {
        problem(mvc.perform(get("/tournaments").header("Authorization", "Bearer not-a-token")).andReturn()
                .getResponse(), 401);
    }

    @Test
    void aManagerIsReadFromItsRoles() throws Exception {
        Caller caller = callerOf(JwtTokens.user(PLAYER, List.of(JwtTokens.role("PLAYER"),
                JwtTokens.role("VENUE_MANAGER", VENUE.value(), ORG_A.value()),
                JwtTokens.role("VENUE_MANAGER", VENUE_B.value(), ORG_B.value()))));

        assertThat(caller).isEqualTo(new Caller(Map.of(VENUE, ORG_A, VENUE_B, ORG_B), false, new PlayerId(PLAYER)));
    }

    @Test
    void aPlayerManagesNothing() throws Exception {
        assertThat(callerOf(JwtTokens.player(PLAYER))).isEqualTo(new Caller(Map.of(), false, new PlayerId(PLAYER)));
    }

    @Test
    void thePlatformAdminIsReadFromItsRole() throws Exception {
        Caller caller = callerOf(JwtTokens.user(PLAYER, List.of(JwtTokens.role("PLATFORM_ADMIN"))));

        assertThat(caller).isEqualTo(new Caller(Map.of(), true, new PlayerId(PLAYER)));
    }

    @Test
    void anotherRoleWithAVenueIsNotAManager() throws Exception {
        Caller caller = callerOf(JwtTokens.user(PLAYER, List.of(JwtTokens.role("GAME_ADMIN", VENUE.value(), ORG_A.value()))));

        assertThat(caller).isEqualTo(new Caller(Map.of(), false, new PlayerId(PLAYER)));
    }

    @Test
    void aManagerRoleWithoutAVenueIsIgnored() throws Exception {
        Caller caller = callerOf(JwtTokens.user(PLAYER, List.of(JwtTokens.role("VENUE_MANAGER"))));

        assertThat(caller.managedVenues()).isEmpty();
    }

    @Test
    void aManagerRoleWithoutAnOrganizationIsIgnored() throws Exception {
        Caller caller = callerOf(JwtTokens.user(PLAYER,
                List.of(Map.of("role", "VENUE_MANAGER", "venueId", VENUE.value().toString()))));

        assertThat(caller.managedVenues()).isEmpty();
    }

    @Test
    void aDeviceReadsButManagesNothing() throws Exception {
        assertThat(callerOf(JwtTokens.device(ORG_A.value()))).isEqualTo(new Caller(Map.of(), false, null));
    }

    @Test
    void aTokenWithoutRolesAndPlayerIsNobody() throws Exception {
        assertThat(callerOf(JwtTokens.withoutClaims())).isEqualTo(new Caller(Map.of(), false, null));
    }

    @Test
    void theListHasDefaults() throws Exception {
        when(queries.list(any(), any())).thenReturn(List.of());

        assertThat(ok("/tournaments", "/tournaments").size()).isZero();

        ArgumentCaptor<TournamentFilter> filter = ArgumentCaptor.forClass(TournamentFilter.class);
        verify(queries).list(any(), filter.capture());
        assertThat(filter.getValue()).isEqualTo(new TournamentFilter(null, null, null, null, false, new Page(20, 0)));
    }

    @Test
    void everyFilterOfTheListReachesTheUseCase() throws Exception {
        UUID game = new UUID(11, 1);
        UUID venue = new UUID(12, 1);
        when(queries.list(any(), any())).thenReturn(List.of(draft(1, ORG_A, CHESS), open(2, ORG_B, FOOSBALL)));

        JsonNode body = ok("/tournaments?status=IN_PROGRESS&gameTypeId=" + game + "&venueId=" + venue
                + "&organizationId=" + ORG_B.value() + "&mine=true&limit=100&offset=3", "/tournaments");

        assertThat(body.size()).isEqualTo(2);
        assertThat(body.get(0).get("name").asString()).isEqualTo("Cup 1");
        assertThat(body.get(1).get("name").asString()).isEqualTo("Cup 2");
        ArgumentCaptor<TournamentFilter> filter = ArgumentCaptor.forClass(TournamentFilter.class);
        verify(queries).list(any(), filter.capture());
        assertThat(filter.getValue()).isEqualTo(new TournamentFilter(TournamentStatus.IN_PROGRESS,
                new GameTypeId(game), new VenueId(venue), new OrganizationId(ORG_B.value()), true, new Page(100, 3)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/tournaments?limit=101", "/tournaments?limit=0", "/tournaments?offset=-1",
            "/tournaments?limit=abc", "/tournaments?status=FINISHED", "/tournaments?gameTypeId=abc",
            "/tournaments?venueId=abc", "/tournaments?organizationId=abc", "/tournaments?mine=maybe",
            "/tournaments/abc", "/tournaments/abc/standings",
            "/tournaments/00000000-0000-0014-0000-000000000001/registrations?limit=101",
            "/tournaments/00000000-0000-0014-0000-000000000001/registrations?offset=-1",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches?limit=501",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches?round=0",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches?round=x",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches?status=PLAYED",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches?participantId= ",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches?venueId=abc",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches/abc",
            "/tournaments/00000000-0000-0014-0000-000000000001/rejected-results?limit=101",
            "/tournaments/00000000-0000-0014-0000-000000000001/rejected-results?limit=0",
            "/tournaments/00000000-0000-0014-0000-000000000001/rejected-results?offset=-1",
            "/tournaments/00000000-0000-0014-0000-000000000001/rejected-results?limit=many",
            "/tournaments/abc/rejected-results"})
    void whatIsNotValidIsABadRequest(String url) throws Exception {
        problem(call(get(url)), 400);

        verifyNoInteractions(queries);
    }

    @Test
    void aDraftCarriesOnlyWhatItHas() throws Exception {
        when(queries.get(any(), any())).thenReturn(draft(1, ORG_A, CHESS));

        JsonNode body = ok(BASE, ONE);

        assertThat(names(body)).containsExactlyInAnyOrder("id", "organizationId", "venueIds", "gameTypeId", "name",
                "status",
                "format", "scoring", "participantKind", "squadSize", "minParticipants", "registeredCount",
                "createdAt");
        assertThat(body.get("id").asString()).isEqualTo(ID.value().toString());
        assertThat(body.get("organizationId").asString()).isEqualTo(ORG_A.value().toString());
        assertThat(body.get("venueIds").size()).isEqualTo(1);
        assertThat(body.get("venueIds").get(0).asString()).isEqualTo(VENUE.value().toString());
        assertThat(body.get("gameTypeId").asString()).isEqualTo(CHESS.value().toString());
        assertThat(body.get("status").asString()).isEqualTo("DRAFT");
        assertThat(body.get("participantKind").asString()).isEqualTo("PLAYER");
        assertThat(body.get("squadSize").asInt()).isEqualTo(1);
        assertThat(body.get("createdAt").asString()).isEqualTo("2026-11-28T10:00:00Z");
        assertThat(body.get("format").get("thirdPlaceMatch").asBoolean()).isFalse();
        ArgumentCaptor<TournamentId> id = ArgumentCaptor.forClass(TournamentId.class);
        verify(queries).get(any(), id.capture());
        assertThat(id.getValue()).isEqualTo(ID);
    }

    @Test
    void aTournamentInProgressCarriesEverything() throws Exception {
        when(queries.get(any(), any())).thenReturn(inProgress());

        JsonNode body = ok(BASE, ONE);

        assertThat(body.get("venueIds").size()).isEqualTo(2);
        assertThat(body.get("venueIds").get(0).asString()).isEqualTo(VENUE.value().toString());
        assertThat(body.get("venueIds").get(1).asString()).isEqualTo(VENUE_A2.value().toString());
        assertThat(body.get("name").asString()).isEqualTo("Winter cup");
        assertThat(body.get("description").asString()).isEqualTo("Fall classic");
        assertThat(body.get("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(body.get("format").get("type").asString()).isEqualTo("SINGLE_ELIMINATION");
        assertThat(body.get("format").get("seeding").asString()).isEqualTo("MANUAL");
        assertThat(body.get("format").get("thirdPlaceMatch").asBoolean()).isTrue();
        assertThat(body.get("scoring").get("win").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(body.get("scoring").get("draw").decimalValue()).isEqualByComparingTo("1");
        assertThat(body.get("scoring").get("loss").decimalValue()).isEqualByComparingTo("0");
        assertThat(body.get("scoring").get("tiebreakers").toString()).isEqualTo("[\"WINS\",\"SCORE_FOR\"]");
        assertThat(body.get("minParticipants").asInt()).isEqualTo(3);
        assertThat(body.get("maxParticipants").asInt()).isEqualTo(16);
        assertThat(body.get("registeredCount").asInt()).isEqualTo(4);
        assertThat(body.get("currentRound").asInt()).isEqualTo(1);
        assertThat(body.get("startsAt").asString()).isEqualTo("2026-12-10T18:00:00Z");
        assertThat(body.get("registrationClosesAt").asString()).isEqualTo("2026-12-09T18:00:00Z");
        assertThat(body.get("startedAt").asString()).isEqualTo("2026-11-28T10:00:00Z");
        assertThat(body.has("completedAt")).isFalse();
    }

    @Test
    void aCompletedTournamentOfSquadsHasNoCurrentRound() throws Exception {
        Registration first = new Registration(new RegistrationId(new UUID(21, 1)), new ParticipantId("squad-1"),
                "Reds", List.of(new Member(new PlayerId(new UUID(2, 1)), "Ann"),
                        new Member(new PlayerId(new UUID(2, 2)), "Bob")), null, NOW);
        Registration second = new Registration(new RegistrationId(new UUID(21, 2)), new ParticipantId("squad-2"),
                "Blues", List.of(new Member(new PlayerId(new UUID(2, 3)), "Cat"),
                        new Member(new PlayerId(new UUID(2, 4)), "Dan")), null, NOW);
        Tournament running = started(open(1, ORG_A, FOOSBALL).register(first, NOW).register(second, NOW), 100);
        Tournament done = running.recordResult(firstRound(running).get(0).id(), byHand(Side.RED),
                NOW.plusSeconds(90));
        when(queries.get(any(), any())).thenReturn(done);

        JsonNode body = ok(BASE, ONE);

        assertThat(body.get("participantKind").asString()).isEqualTo("SQUAD");
        assertThat(body.get("squadSize").asInt()).isEqualTo(2);
        assertThat(body.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(body.get("completedAt").asString()).isEqualTo("2026-11-28T10:01:30Z");
        assertThat(body.has("currentRound")).isFalse();
    }

    @Test
    void aTournamentThatCannotBeSeenIsNotFound() throws Exception {
        when(queries.get(any(), any())).thenThrow(new TournamentNotFoundException());

        MockHttpServletResponse response = call(get(BASE));

        assertThat(problem(response, 404).get("detail").asString()).isEqualTo("Tournament not found");
        assertThat(CONTRACT.validateResponse("get", ONE, 404, response.getContentAsString())).isEmpty();
    }

    @Test
    void registrationsCarryTheirMembersAndSeed() throws Exception {
        Registration seeded = solo(1).withSeed(2);
        when(queries.registrations(any(), any(), any())).thenReturn(List.of(seeded, solo(2)));

        JsonNode body = ok(BASE + "/registrations", ONE + "/registrations");

        assertThat(names(body.get(0))).containsExactlyInAnyOrder("id", "tournamentId", "participantId",
                "displayName", "members", "seed", "registeredAt");
        assertThat(names(body.get(1))).containsExactlyInAnyOrder("id", "tournamentId", "participantId",
                "displayName", "members", "registeredAt");
        assertThat(body.get(0).get("id").asString()).isEqualTo(seeded.id().value().toString());
        assertThat(body.get(0).get("tournamentId").asString()).isEqualTo(ID.value().toString());
        assertThat(body.get(0).get("participantId").asString()).isEqualTo(PLAYER.toString());
        assertThat(body.get(0).get("seed").asInt()).isEqualTo(2);
        assertThat(body.get(0).get("registeredAt").asString()).isEqualTo("2026-11-28T10:00:01Z");
        assertThat(body.get(0).get("members").get(0).get("playerId").asString()).isEqualTo(PLAYER.toString());
        assertThat(body.get(0).get("members").get(0).get("displayName").asString()).isEqualTo("Player 1");
        verify(queries).registrations(any(), org.mockito.ArgumentMatchers.eq(ID),
                org.mockito.ArgumentMatchers.eq(new Page(20, 0)));
    }

    @Test
    void registrationsArePaged() throws Exception {
        when(queries.registrations(any(), any(), any())).thenReturn(List.of());

        ok(BASE + "/registrations?limit=100&offset=7", ONE + "/registrations");

        verify(queries).registrations(any(), any(), org.mockito.ArgumentMatchers.eq(new Page(100, 7)));
    }

    @Test
    void theMatchesHaveDefaultsAndFilters() throws Exception {
        when(queries.matches(any(), any(), any())).thenReturn(List.of());

        ok(BASE + "/matches", ONE + "/matches");
        ok(BASE + "/matches?round=2&status=READY&participantId=squad-1&limit=500&offset=4", ONE + "/matches");

        ArgumentCaptor<MatchFilter> filter = ArgumentCaptor.forClass(MatchFilter.class);
        verify(queries, org.mockito.Mockito.times(2)).matches(any(), org.mockito.ArgumentMatchers.eq(ID),
                filter.capture());
        assertThat(filter.getAllValues()).containsExactly(
                new MatchFilter(null, null, null, null, new Page(100, 0)),
                new MatchFilter(2, TournamentMatchStatus.READY, new ParticipantId("squad-1"), null, new Page(500, 4)));
    }

    @Test
    void aMatchShowsSidesDestinationAndResult() throws Exception {
        Tournament running = inProgress();
        TournamentMatch first = firstRound(running).get(0);
        Tournament played = running.recordResult(first.id(), fromMatch(Side.BLUE), NOW.plusSeconds(60));
        List<TournamentMatch> matches = new ArrayList<>(played.bracket().matches());
        matches.sort((a, b) -> a.round() != b.round() ? a.round() - b.round() : a.slot() - b.slot());
        when(queries.matches(any(), any(), any())).thenReturn(matches);

        JsonNode body = ok(BASE + "/matches", ONE + "/matches");

        JsonNode done = body.get(0);
        assertThat(names(done)).containsExactlyInAnyOrder("id", "tournamentId", "round", "slot", "thirdPlace",
                "status", "sides", "advancesTo", "result");
        assertThat(done.get("id").asString()).isEqualTo(first.id().value().toString());
        assertThat(done.get("tournamentId").asString()).isEqualTo(ID.value().toString());
        assertThat(done.get("round").asInt()).isEqualTo(1);
        assertThat(done.get("slot").asInt()).isZero();
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.get("sides").get(0).get("side").asString()).isEqualTo("RED");
        assertThat(done.get("sides").get(0).get("participantId").asString()).isEqualTo(first.red().id().value());
        assertThat(done.get("sides").get(0).get("displayName").asString()).isEqualTo(first.red().displayName());
        assertThat(done.get("sides").get(1).get("side").asString()).isEqualTo("BLUE");
        assertThat(done.get("sides").get(1).get("participantId").asString()).isEqualTo(first.blue().id().value());
        assertThat(done.get("advancesTo").get("tournamentMatchId").asString())
                .isEqualTo(first.winnerGoesTo().matchId().value().toString());
        assertThat(done.get("advancesTo").get("side").asString()).isEqualTo(first.winnerGoesTo().side().name());
        JsonNode result = done.get("result");
        assertThat(result.get("source").asString()).isEqualTo("MATCH");
        assertThat(result.get("winnerSide").asString()).isEqualTo("BLUE");
        assertThat(result.get("redScore").asInt()).isEqualTo(7);
        assertThat(result.get("blueScore").asInt()).isEqualTo(3);
        assertThat(result.get("matchId").asString()).isEqualTo(new UUID(30, 1).toString());
        assertThat(result.get("completedAt").asString()).isEqualTo("2026-11-28T10:01:00Z");

        JsonNode ready = body.get(1);
        assertThat(ready.get("status").asString()).isEqualTo("READY");
        assertThat(ready.has("result")).isFalse();

        JsonNode last = body.get(body.size() - 1);
        assertThat(last.get("thirdPlace").asBoolean()).isTrue();
        assertThat(last.has("advancesTo")).isFalse();
        assertThat(last.get("status").asString()).isEqualTo("PENDING");
        long empty = 0;
        for (JsonNode side : last.get("sides")) {
            if (names(side).equals(Set.of("side"))) {
                empty++;
            }
        }
        assertThat(empty).isEqualTo(1);
    }

    @Test
    void aByeHasAnEmptySideAndNoMatchId() throws Exception {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2, 3), 100);
        TournamentMatch bye = firstRound(running).stream()
                .filter(match -> match.outcome() != null).findFirst().orElseThrow();
        when(queries.match(any(), any(), any())).thenReturn(bye);

        JsonNode body = ok(BASE + "/matches/" + bye.id().value(), ONE + "/matches/{tournamentMatchId}");

        assertThat(body.get("result").get("source").asString()).isEqualTo("BYE");
        assertThat(body.get("result").has("matchId")).isFalse();
        long empty = 0;
        for (JsonNode side : body.get("sides")) {
            if (names(side).equals(Set.of("side"))) {
                empty++;
            }
        }
        assertThat(empty).isEqualTo(1);
        verify(queries).match(any(), org.mockito.ArgumentMatchers.eq(ID),
                org.mockito.ArgumentMatchers.eq(bye.id()));
    }

    @Test
    void aMatchThatDoesNotExistIsNotFound() throws Exception {
        TournamentMatchId missing = new TournamentMatchId(new UUID(22, 999));
        when(queries.match(any(), any(), any())).thenThrow(new UnknownTournamentMatchException(missing));

        JsonNode body = problem(call(get(BASE + "/matches/" + missing.value())), 404);

        assertThat(body.get("detail").asString()).isEqualTo("Tournament match " + missing.value() + " not found");
    }

    @Test
    void standingsOmitTheRoundOfWhoIsStillIn() throws Exception {
        Tournament running = started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100);
        Tournament done = running.recordResult(firstRound(running).get(0).id(), byHand(Side.RED),
                NOW.plusSeconds(90));
        when(queries.standings(any(), any())).thenReturn(done.standings());

        JsonNode body = ok(BASE + "/standings", ONE + "/standings");

        assertThat(names(body.get(0))).containsExactlyInAnyOrder("rank", "participantId", "displayName", "played",
                "wins", "draws", "losses", "points", "scoreFor", "scoreAgainst");
        assertThat(body.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(body.get(0).get("wins").asInt()).isEqualTo(1);
        assertThat(body.get(0).get("losses").asInt()).isZero();
        assertThat(body.get(0).get("scoreFor").asInt()).isEqualTo(1);
        assertThat(body.get(0).get("scoreAgainst").asInt()).isZero();
        assertThat(body.get(0).get("points").decimalValue()).isEqualByComparingTo("3");
        assertThat(body.get(0).get("participantId").asString())
                .isEqualTo(done.standings().get(0).entrant().id().value());
        assertThat(body.get(1).get("rank").asInt()).isEqualTo(2);
        assertThat(body.get(1).get("played").asInt()).isEqualTo(1);
        assertThat(body.get(1).get("scoreFor").asInt()).isZero();
        assertThat(body.get(1).get("scoreAgainst").asInt()).isEqualTo(1);
        assertThat(body.get(1).get("eliminatedInRound").asInt()).isEqualTo(1);
        verify(queries).standings(any(), org.mockito.ArgumentMatchers.eq(ID));
    }

    @Test
    void theMatchesOfAVenueAreThoseOnItsTables() throws Exception {
        when(queries.matches(any(), any(), any())).thenReturn(List.of());

        ok(BASE + "/matches?venueId=" + VENUE_A2.value() + "&status=READY", ONE + "/matches");

        ArgumentCaptor<MatchFilter> filter = ArgumentCaptor.forClass(MatchFilter.class);
        verify(queries).matches(any(), org.mockito.ArgumentMatchers.eq(ID), filter.capture());
        assertThat(filter.getValue()).isEqualTo(
                new MatchFilter(null, TournamentMatchStatus.READY, null, VENUE_A2, new Page(100, 0)));
    }

    @Test
    void aMatchShowsItsTableAndTheResultWhereItWasPlayed() throws Exception {
        Tournament running = inProgress();
        TournamentMatch first = firstRound(running).get(0);
        TournamentMatch second = firstRound(running).get(1);
        MatchTable table = new MatchTable(VENUE, TABLE);
        MatchTable other = new MatchTable(VENUE_A2, TABLE_A2);
        Tournament played = running.putOnTable(first.id(), table).putOnTable(second.id(), other)
                .recordResult(first.id(), new Outcome(Side.BLUE, 7, 3, ResultSource.MATCH,
                        new MatchId(new UUID(30, 1)), NOW.plusSeconds(60), table), NOW.plusSeconds(60));
        when(queries.matches(any(), any(), any())).thenReturn(List.of(
                played.bracket().find(first.id()).orElseThrow(), played.bracket().find(second.id()).orElseThrow()));

        JsonNode body = ok(BASE + "/matches", ONE + "/matches");

        JsonNode done = body.get(0);
        assertThat(names(done)).containsExactlyInAnyOrder("id", "tournamentId", "round", "slot", "thirdPlace",
                "status", "sides", "advancesTo", "table", "result");
        assertThat(done.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.get("table").get("venueId").asString()).isEqualTo(VENUE.value().toString());
        assertThat(done.get("table").get("tableId").asString()).isEqualTo(TABLE.value().toString());
        assertThat(names(done.get("result"))).containsExactlyInAnyOrder("source", "winnerSide", "redScore",
                "blueScore", "matchId", "venueId", "tableId", "completedAt");
        assertThat(done.get("result").get("venueId").asString()).isEqualTo(VENUE.value().toString());
        assertThat(done.get("result").get("tableId").asString()).isEqualTo(TABLE.value().toString());
        JsonNode waiting = body.get(1);
        assertThat(waiting.get("status").asString()).isEqualTo("READY");
        assertThat(names(waiting.get("table"))).containsExactlyInAnyOrder("venueId", "tableId");
        assertThat(waiting.get("table").get("venueId").asString()).isEqualTo(VENUE_A2.value().toString());
        assertThat(waiting.get("table").get("tableId").asString()).isEqualTo(TABLE_A2.value().toString());
        assertThat(waiting.has("result")).isFalse();
    }

    @Test
    void aResultByHandAtATableHasTheTableButNoMatchId() throws Exception {
        Tournament running = inProgress();
        TournamentMatch first = firstRound(running).get(0);
        MatchTable table = new MatchTable(VENUE_A2, TABLE_A2);
        Tournament played = running.putOnTable(first.id(), table).recordResult(first.id(),
                new Outcome(Side.RED, 1, 0, ResultSource.MANUAL, null, NOW.plusSeconds(90), table),
                NOW.plusSeconds(90));
        when(queries.match(any(), any(), any())).thenReturn(played.bracket().find(first.id()).orElseThrow());

        JsonNode body = ok(BASE + "/matches/" + first.id().value(), ONE + "/matches/{tournamentMatchId}");

        JsonNode result = body.get("result");
        assertThat(result.get("source").asString()).isEqualTo("MANUAL");
        assertThat(result.has("matchId")).isFalse();
        assertThat(result.get("venueId").asString()).isEqualTo(VENUE_A2.value().toString());
        assertThat(result.get("tableId").asString()).isEqualTo(TABLE_A2.value().toString());
    }

    @Test
    void aResultByHandWithoutATableSaysNothingOfWhereItWasPlayed() throws Exception {
        Tournament running = inProgress();
        TournamentMatch first = firstRound(running).get(0);
        Tournament played = running.recordResult(first.id(), byHand(Side.RED), NOW.plusSeconds(90));
        when(queries.match(any(), any(), any())).thenReturn(played.bracket().find(first.id()).orElseThrow());

        JsonNode body = ok(BASE + "/matches/" + first.id().value(), ONE + "/matches/{tournamentMatchId}");

        assertThat(body.has("table")).isFalse();
        assertThat(names(body.get("result"))).containsExactlyInAnyOrder("source", "winnerSide", "redScore",
                "blueScore", "completedAt");
    }

    @Test
    void theRejectedResultsCarryWhatTheHubSent() throws Exception {
        when(queries.rejectedResults(any(), any(), any())).thenReturn(List.of(fromAnotherTable(), withoutTable()));

        JsonNode body = ok(BASE + "/rejected-results", ONE + "/rejected-results");

        assertThat(body.size()).isEqualTo(2);
        JsonNode full = body.get(0);
        assertThat(names(full)).containsExactlyInAnyOrder("matchId", "tournamentMatchId", "reason", "venueId",
                "tableId", "gameTypeId", "winnerSide", "redParticipantId", "blueParticipantId", "redScore",
                "blueScore", "endedAt", "receivedAt");
        assertThat(full.get("matchId").asString()).isEqualTo(new UUID(31, 1).toString());
        assertThat(full.get("tournamentMatchId").asString()).isEqualTo(new UUID(22, 100).toString());
        assertThat(full.get("reason").asString()).isEqualTo("OTHER_TABLE");
        assertThat(full.get("venueId").asString()).isEqualTo(VENUE_A2.value().toString());
        assertThat(full.get("tableId").asString()).isEqualTo(TABLE_A2.value().toString());
        assertThat(full.get("gameTypeId").asString()).isEqualTo(CHESS.value().toString());
        assertThat(full.get("winnerSide").asString()).isEqualTo("RED");
        assertThat(full.get("redParticipantId").asString()).isEqualTo("ada");
        assertThat(full.get("blueParticipantId").asString()).isEqualTo("bob");
        assertThat(full.get("redScore").asInt()).isEqualTo(5);
        assertThat(full.get("blueScore").asInt()).isEqualTo(3);
        assertThat(full.get("endedAt").asString()).isEqualTo("2026-11-28T10:01:40Z");
        assertThat(full.get("receivedAt").asString()).isEqualTo("2026-11-28T10:01:41Z");
        assertThat(names(body.get(1))).containsExactlyInAnyOrder("matchId", "tournamentMatchId", "reason",
                "redScore", "blueScore", "endedAt", "receivedAt");
        assertThat(body.get(1).get("reason").asString()).isEqualTo("NOT_ON_A_TABLE");
        verify(queries).rejectedResults(new Caller(Map.of(), false, new PlayerId(PLAYER)), ID, new Page(20, 0));
    }

    @Test
    void theRejectedResultsArePaged() throws Exception {
        when(queries.rejectedResults(any(), any(), any())).thenReturn(List.of());

        assertThat(ok(BASE + "/rejected-results?limit=100&offset=5", ONE + "/rejected-results").size()).isZero();

        verify(queries).rejectedResults(any(), org.mockito.ArgumentMatchers.eq(ID),
                org.mockito.ArgumentMatchers.eq(new Page(100, 5)));
    }

    @Test
    void onlyTheManagersOfTheVenuesReadTheRejectedResults() throws Exception {
        when(queries.rejectedResults(any(), any(), any())).thenThrow(
                new ForbiddenException("Only the managers of the venues of the tournament read its rejected results"));

        MockHttpServletResponse response = call(get(BASE + "/rejected-results"));

        problem(response, 403);
        assertThat(CONTRACT.declares("get", ONE + "/rejected-results", 403)).isTrue();
        assertThat(CONTRACT.validateResponse("get", ONE + "/rejected-results", 403, response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void theRejectedResultsOfATournamentThatCannotBeSeenAreNotFound() throws Exception {
        when(queries.rejectedResults(any(), any(), any())).thenThrow(new TournamentNotFoundException());

        MockHttpServletResponse response = call(get(BASE + "/rejected-results"));

        problem(response, 404);
        assertThat(CONTRACT.validateResponse("get", ONE + "/rejected-results", 404, response.getContentAsString()))
                .isEmpty();
    }
}
