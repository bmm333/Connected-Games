package com.connectedgames.tournament.adapters.in.web;

import static com.connectedgames.tournament.application.AppFixtures.CHESS;
import static com.connectedgames.tournament.application.AppFixtures.ORG_A;
import static com.connectedgames.tournament.application.AppFixtures.ORG_B;
import static com.connectedgames.tournament.application.AppFixtures.TABLE;
import static com.connectedgames.tournament.application.AppFixtures.TABLE_B;
import static com.connectedgames.tournament.application.AppFixtures.VENUE;
import static com.connectedgames.tournament.application.AppFixtures.VENUE_B;
import static com.connectedgames.tournament.application.AppFixtures.open;
import static com.connectedgames.tournament.application.AppFixtures.started;
import static com.connectedgames.tournament.application.AppFixtures.withPlayers;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.connectedgames.tournament.application.ForbiddenException;
import com.connectedgames.tournament.application.TournamentNotFoundException;
import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.ChooseTablesUseCase;
import com.connectedgames.tournament.application.port.out.CatalogUnavailableException;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.bracket.ResultNotAllowedException;
import com.connectedgames.tournament.domain.bracket.UnknownTournamentMatchException;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.match.TournamentMatch;
import com.connectedgames.tournament.domain.tournament.TournamentConflictException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(TournamentTableController.class)
@Import(SecurityConfiguration.class)
class TournamentTableControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final UUID PLAYER = new UUID(2, 1);
    private static final TournamentId ID = new TournamentId(new UUID(20, 1));
    private static final TournamentMatchId MATCH = new TournamentMatchId(new UUID(22, 100));
    private static final String TABLE_PATH = "/tournaments/" + ID.value() + "/matches/" + MATCH.value() + "/table";
    private static final String CONTRACT_TABLE = "/tournaments/{tournamentId}/matches/{tournamentMatchId}/table";
    private static final String CHOICE = "{\"venueId\":\"%s\",\"tableId\":\"%s\"}".formatted(VENUE.value(),
            TABLE.value());
    private static final Caller MANAGER = new Caller(Map.of(VENUE, ORG_A), false, new PlayerId(PLAYER));

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private ChooseTablesUseCase tables;

    private static TournamentMatch ready() {
        return started(withPlayers(open(1, ORG_A, CHESS), 1, 2), 100).bracket().matches().get(0);
    }

    private static MockHttpServletRequestBuilder choose(String body) {
        return put(TABLE_PATH).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static RequestPostProcessor manager() {
        return JwtTokens.user(PLAYER, List.of(JwtTokens.role("VENUE_MANAGER", VENUE.value(), ORG_A.value())));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.with(manager())).andReturn().getResponse();
    }

    private JsonNode ok(MockHttpServletRequestBuilder request, String method) throws Exception {
        MockHttpServletResponse response = send(request);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(CONTRACT.validateResponse(method, CONTRACT_TABLE, 200, response.getContentAsString())).isEmpty();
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

    private void problemOfTheContract(String method, MockHttpServletResponse response, int status)
            throws Exception {
        problem(response, status);
        assertThat(CONTRACT.declares(method, CONTRACT_TABLE, status)).as(method + " " + status).isTrue();
        assertThat(CONTRACT.validateResponse(method, CONTRACT_TABLE, status, response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void everyRouteNeedsAToken() throws Exception {
        problemOfTheContract("put", mvc.perform(choose(CHOICE)).andReturn().getResponse(), 401);
        problemOfTheContract("delete", mvc.perform(delete(TABLE_PATH)).andReturn().getResponse(), 401);

        verifyNoInteractions(tables);
    }

    @Test
    void aMatchIsPutOnTheTableOfTheBody() throws Exception {
        when(tables.putOnTable(any(), any(), any(), any())).thenReturn(ready().withTable(new MatchTable(VENUE, TABLE)));

        JsonNode body = ok(choose(CHOICE), "put");

        assertThat(body.get("id").asString()).isEqualTo(MATCH.value().toString());
        assertThat(body.get("tournamentId").asString()).isEqualTo(ID.value().toString());
        assertThat(body.get("status").asString()).isEqualTo("READY");
        assertThat(body.get("table").get("venueId").asString()).isEqualTo(VENUE.value().toString());
        assertThat(body.get("table").get("tableId").asString()).isEqualTo(TABLE.value().toString());
        assertThat(body.has("result")).isFalse();
        verify(tables).putOnTable(MANAGER, ID, MATCH, new MatchTable(VENUE, TABLE));
    }

    @Test
    void theCallerIsTheOneOfTheToken() throws Exception {
        when(tables.putOnTable(any(), any(), any(), any())).thenReturn(ready().withTable(new MatchTable(VENUE_B,
                TABLE_B)));
        String otherChoice = "{\"tableId\":\"%s\",\"venueId\":\"%s\"}".formatted(TABLE_B.value(), VENUE_B.value());

        mvc.perform(choose(otherChoice).with(JwtTokens.user(PLAYER,
                List.of(JwtTokens.role("VENUE_MANAGER", VENUE_B.value(), ORG_B.value()))))).andReturn();
        mvc.perform(choose(otherChoice).with(JwtTokens.user(PLAYER, List.of(JwtTokens.role("PLATFORM_ADMIN")))))
                .andReturn();

        verify(tables).putOnTable(new Caller(Map.of(VENUE_B, ORG_B), false, new PlayerId(PLAYER)), ID, MATCH,
                new MatchTable(VENUE_B, TABLE_B));
        verify(tables).putOnTable(new Caller(Map.of(), true, new PlayerId(PLAYER)), ID, MATCH,
                new MatchTable(VENUE_B, TABLE_B));
    }

    @Test
    void aMatchIsTakenOffItsTable() throws Exception {
        when(tables.freeTable(any(), any(), any())).thenReturn(ready());

        JsonNode body = ok(delete(TABLE_PATH), "delete");

        assertThat(body.get("id").asString()).isEqualTo(MATCH.value().toString());
        assertThat(body.get("status").asString()).isEqualTo("READY");
        assertThat(body.has("table")).isFalse();
        verify(tables).freeTable(MANAGER, ID, MATCH);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"venueId\":\"{venue}\"}", "{\"tableId\":\"{table}\"}",
            "{\"venueId\":null,\"tableId\":\"{table}\"}", "{\"venueId\":\"{venue}\",\"tableId\":null}",
            "{\"venueId\":\"bar-belvedere\",\"tableId\":\"{table}\"}",
            "{\"venueId\":\"{venue}\",\"tableId\":\"table-2\"}", "{\"venueId\":5,\"tableId\":\"{table}\"}",
            "{\"venueId\":{},\"tableId\":\"{table}\"}", "{\"venueId\":[\"{venue}\"],\"tableId\":\"{table}\"}",
            "[]", "5", "\"{table}\"", "true", "null", "", "{\"venueId\":"})
    void aChoiceThatIsNotValidIsABadRequest(String body) throws Exception {
        String sent = body.replace("{venue}", VENUE.value().toString()).replace("{table}", TABLE.value().toString());

        problemOfTheContract("put", send(choose(sent)), 400);

        verifyNoInteractions(tables);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/tournaments/abc/matches/00000000-0000-0016-0000-000000000064/table",
            "/tournaments/00000000-0000-0014-0000-000000000001/matches/abc/table"})
    void anIdThatIsNotAUuidIsABadRequest(String path) throws Exception {
        problem(send(put(path).contentType(MediaType.APPLICATION_JSON).content(CHOICE)), 400);
        problem(send(delete(path)), 400);

        verifyNoInteractions(tables);
    }

    static Stream<Arguments> failuresOfBoth() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only the organizer or a manager of the venue can do this"), 403),
                Arguments.of(new TournamentNotFoundException(), 404),
                Arguments.of(new UnknownTournamentMatchException(MATCH), 404),
                Arguments.of(new TournamentConflictException("The tournament is not in progress"), 409),
                Arguments.of(new ResultNotAllowedException("A match with a result keeps its table"), 409));
    }

    static Stream<Arguments> failuresOfAChoice() {
        return Stream.concat(failuresOfBoth(), Stream.of(
                Arguments.of(new IllegalArgumentException("The table is not for the game of the tournament"), 400),
                Arguments.of(new CatalogUnavailableException("The catalog does not answer http://internal:8102",
                        new RuntimeException("connection refused")), 503)));
    }

    @ParameterizedTest
    @MethodSource("failuresOfAChoice")
    void everyFailureOfAChoiceIsAProblemOfTheContract(RuntimeException failure, int status) throws Exception {
        doThrow(failure).when(tables).putOnTable(any(), any(), any(), any());

        problemOfTheContract("put", send(choose(CHOICE)), status);
    }

    @ParameterizedTest
    @MethodSource("failuresOfBoth")
    void everyFailureOfTakingAMatchOffIsAProblemOfTheContract(RuntimeException failure, int status)
            throws Exception {
        doThrow(failure).when(tables).freeTable(any(), any(), any());

        problemOfTheContract("delete", send(delete(TABLE_PATH)), status);
    }

    @Test
    void theReasonOfARefusedTableIsTold() throws Exception {
        doThrow(new IllegalArgumentException("The table is not for the game of the tournament"))
                .when(tables).putOnTable(any(), any(), any(), any());

        JsonNode body = problem(send(choose(CHOICE)), 400);

        assertThat(body.get("detail").asString()).isEqualTo("The table is not for the game of the tournament");
    }

    @Test
    void theCatalogAddressStaysInsideTheService() throws Exception {
        doThrow(new CatalogUnavailableException("The catalog does not answer http://internal:8102",
                new RuntimeException("connection refused"))).when(tables).putOnTable(any(), any(), any(), any());

        JsonNode body = problem(send(choose(CHOICE)), 503);

        assertThat(body.get("detail").asString()).isEqualTo("The catalog is not available, try again later");
    }
}
