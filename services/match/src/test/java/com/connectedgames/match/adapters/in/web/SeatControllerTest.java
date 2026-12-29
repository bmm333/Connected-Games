package com.connectedgames.match.adapters.in.web;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

import com.connectedgames.match.application.HubOfflineException;
import com.connectedgames.match.application.InvalidRequestException;
import com.connectedgames.match.application.NotAPlayerException;
import com.connectedgames.match.application.SeatRequestNotFoundException;
import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.in.GetSeatRequestUseCase;
import com.connectedgames.match.application.port.in.LeaveSeatUseCase;
import com.connectedgames.match.application.port.in.TakeSeat;
import com.connectedgames.match.application.port.in.TakeSeatUseCase;
import com.connectedgames.match.application.port.out.CommandNotSentException;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@WebMvcTest(SeatController.class)
@Import(SecurityConfiguration.class)
class SeatControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final String SEATS = "/tables/{tableId}/seats";
    private static final String MINE = "/tables/{tableId}/seats/mine";
    private static final String REQUEST = "/seat-requests/{requestId}";
    private static final String PLAYER = UUID.randomUUID().toString();
    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final TableId TABLE = new TableId(UUID.randomUUID());
    private static final Instant NOW = Instant.parse("2026-12-29T20:00:00Z");
    private static final SeatRequest JOIN = SeatRequest.join(new SeatRequestId(UUID.randomUUID()), VENUE, TABLE,
            new PlayerId(PLAYER), Side.RED, NOW);
    private static final SeatRequest LEAVE = SeatRequest.leave(new SeatRequestId(UUID.randomUUID()), VENUE, TABLE,
            new PlayerId(PLAYER), NOW);
    private static final String BODY = """
            {"venueId":"%s","side":"RED","joinCode":"k3v9x2","displayName":"Anna"}""".formatted(VENUE.value());

    @Autowired MockMvc mvc;
    @MockitoBean TakeSeatUseCase takeSeat;
    @MockitoBean LeaveSeatUseCase leaveSeat;
    @MockitoBean GetSeatRequestUseCase getSeatRequest;

    private static RequestPostProcessor guest() {
        return jwt().jwt(token -> token.claim("kind", "GUEST").claim("playerId", PLAYER));
    }

    private MockHttpServletResponse perform(MockHttpServletRequestBuilder request, RequestPostProcessor token)
            throws Exception {
        if (token != null) {
            request.with(token);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private MockHttpServletResponse take(String body, RequestPostProcessor token) throws Exception {
        return perform(post(SEATS, TABLE.value()).contentType(MediaType.APPLICATION_JSON).content(body), token);
    }

    private static void followsTheContract(String method, String path, MockHttpServletResponse response)
            throws Exception {
        assertThat(CONTRACT.validateResponse(method, path, response.getStatus(), response.getContentAsString()))
                .isEmpty();
    }

    private static void isAProblem(MockHttpServletResponse response, int status) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    @Test
    void aGuestTakesASeatAndIsToldWhereToFollowIt() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenReturn(JOIN);

        MockHttpServletResponse response = take(BODY, guest());

        assertThat(response.getStatus()).isEqualTo(202);
        assertThat(response.getHeader("Location")).isEqualTo("/seat-requests/" + JOIN.id().value());
        assertThat(response.getContentAsString()).contains("\"status\":\"PENDING\"", "\"kind\":\"JOIN\"",
                "\"side\":\"RED\"", "\"id\":\"" + JOIN.id().value() + "\"");
        followsTheContract("post", SEATS, response);
    }

    @Test
    void theLocationKeepsThePathOfTheService() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenReturn(JOIN);

        MockHttpServletResponse response = perform(post("/api/match" + SEATS, TABLE.value()).contextPath("/api/match")
                .contentType(MediaType.APPLICATION_JSON).content(BODY), guest());

        assertThat(response.getHeader("Location")).isEqualTo("/api/match/seat-requests/" + JOIN.id().value());
    }

    @Test
    void theUseCaseGetsTheTokenAndTheBody() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenReturn(JOIN);

        take(BODY, guest());

        verify(takeSeat).takeSeat(new Caller("GUEST", PLAYER),
                new TakeSeat(VENUE, TABLE, Side.RED, "k3v9x2", "Anna"));
    }

    @Test
    void thePlayerAndTheVenueAreNotInTheAnswer() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenReturn(JOIN);

        String body = take(BODY, guest()).getContentAsString();

        assertThat(body).doesNotContain("playerId", "venueId", "createdAt", PLAYER, "reason");
    }

    @Test
    void withoutATokenNobodyTakesASeat() throws Exception {
        MockHttpServletResponse response = take(BODY, null);

        isAProblem(response, 401);
        followsTheContract("post", SEATS, response);
        verifyNoInteractions(takeSeat);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\",\"participantId\":\"someone\"}",
            "{\"side\":\"RED\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"joinCode\":\"k3v9x2\"}",
            "{\"venueId\":\"not-a-uuid\",\"side\":\"RED\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":7,\"side\":\"RED\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":\"GREEN\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":\"red\",\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":0,\"joinCode\":\"k3v9x2\",\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"joinCode\":123456,\"displayName\":\"Anna\"}",
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"joinCode\":\"k3v9x2\",\"displayName\":[\"Anna\"]}",
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"joinCode\":\"k3v9x2\",\"displayName\":null}",
            "{\"venueId\":\"%s\",\"side\":\"RED\",\"joinCode\":true,\"displayName\":\"Anna\"}",
            "[]",
            "\"RED\"",
            "not json",
            ""})
    void aBodyThatIsNotASeatRequestIsABadRequest(String template) throws Exception {
        MockHttpServletResponse response = take(template.formatted(VENUE.value()), guest());

        isAProblem(response, 400);
        followsTheContract("post", SEATS, response);
        verifyNoInteractions(takeSeat);
    }

    @Test
    void aTableIdThatIsNotAUuidIsABadRequest() throws Exception {
        MockHttpServletResponse response = perform(post(SEATS, "table-5").contentType(MediaType.APPLICATION_JSON)
                .content(BODY), guest());

        isAProblem(response, 400);
        verifyNoInteractions(takeSeat);
    }

    @Test
    void aDisplayNameRefusedByTheRulesIsABadRequest() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenThrow(new InvalidRequestException("displayName must have 1 to 40 characters"));

        MockHttpServletResponse response = take(BODY, guest());

        isAProblem(response, 400);
        assertThat(response.getContentAsString()).contains("1 to 40");
        followsTheContract("post", SEATS, response);
    }

    @Test
    void aTokenThatIsNotOfAPlayerIsForbidden() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenThrow(new NotAPlayerException());

        MockHttpServletResponse response = take(BODY, jwt().jwt(token -> token.claim("kind", "DEVICE")));

        isAProblem(response, 403);
        followsTheContract("post", SEATS, response);
        verify(takeSeat).takeSeat(new Caller("DEVICE", null), new TakeSeat(VENUE, TABLE, Side.RED, "k3v9x2", "Anna"));
    }

    @Test
    void whenTheHubIsOfflineTheServiceIsUnavailable() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenThrow(new HubOfflineException());

        MockHttpServletResponse response = take(BODY, guest());

        isAProblem(response, 503);
        followsTheContract("post", SEATS, response);
    }

    @Test
    void whenTheCommandCannotLeaveTheServiceIsUnavailable() throws Exception {
        when(takeSeat.takeSeat(any(), any())).thenThrow(new CommandNotSentException("broker down", null));

        MockHttpServletResponse response = take(BODY, guest());

        isAProblem(response, 503);
        followsTheContract("post", SEATS, response);
    }

    @Test
    void aPlayerLeavesItsSeat() throws Exception {
        when(leaveSeat.leaveSeat(any(), any(), any())).thenReturn(LEAVE);

        MockHttpServletResponse response = perform(delete(MINE, TABLE.value()).param("venueId",
                VENUE.value().toString()), guest());

        assertThat(response.getStatus()).isEqualTo(202);
        assertThat(response.getHeader("Location")).isEqualTo("/seat-requests/" + LEAVE.id().value());
        assertThat(response.getContentAsString()).contains("\"kind\":\"LEAVE\"").doesNotContain("\"side\"");
        followsTheContract("delete", MINE, response);
        verify(leaveSeat).leaveSeat(new Caller("GUEST", PLAYER), VENUE, TABLE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid"})
    void leavingNeedsTheVenue(String venueId) throws Exception {
        MockHttpServletResponse response = perform(delete(MINE, TABLE.value()).param("venueId", venueId), guest());

        isAProblem(response, 400);
        followsTheContract("delete", MINE, response);
        verifyNoInteractions(leaveSeat);
    }

    @Test
    void leavingWithoutTheVenueIsABadRequest() throws Exception {
        MockHttpServletResponse response = perform(delete(MINE, TABLE.value()), guest());

        isAProblem(response, 400);
        verifyNoInteractions(leaveSeat);
    }

    @Test
    void withoutATokenNobodyLeaves() throws Exception {
        MockHttpServletResponse response = perform(delete(MINE, TABLE.value())
                .param("venueId", VENUE.value().toString()), null);

        isAProblem(response, 401);
        followsTheContract("delete", MINE, response);
        verifyNoInteractions(leaveSeat);
    }

    @Test
    void aDisplayCannotLeave() throws Exception {
        when(leaveSeat.leaveSeat(any(), any(), any())).thenThrow(new NotAPlayerException());

        MockHttpServletResponse response = perform(delete(MINE, TABLE.value())
                .param("venueId", VENUE.value().toString()), jwt().jwt(token -> token.claim("kind", "DEVICE")));

        isAProblem(response, 403);
        followsTheContract("delete", MINE, response);
    }

    @Test
    void leavingWhenTheHubIsOfflineIsUnavailable() throws Exception {
        when(leaveSeat.leaveSeat(any(), any(), any())).thenThrow(new HubOfflineException());

        MockHttpServletResponse response = perform(delete(MINE, TABLE.value())
                .param("venueId", VENUE.value().toString()), guest());

        isAProblem(response, 503);
        followsTheContract("delete", MINE, response);
    }

    @Test
    void thePlayerFollowsItsRequest() throws Exception {
        when(getSeatRequest.getSeatRequest(new Caller("GUEST", PLAYER), JOIN.id())).thenReturn(JOIN);

        MockHttpServletResponse response = perform(get(REQUEST, JOIN.id().value()), guest());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"status\":\"PENDING\"");
        followsTheContract("get", REQUEST, response);
    }

    @Test
    void aRefusalShowsItsReason() throws Exception {
        SeatRequest refused = JOIN.refuse(RefusalReason.BAD_CODE);
        when(getSeatRequest.getSeatRequest(any(), any())).thenReturn(refused);

        MockHttpServletResponse response = perform(get(REQUEST, JOIN.id().value()), guest());

        assertThat(response.getContentAsString()).contains("\"status\":\"REFUSED\"", "\"reason\":\"BAD_CODE\"");
        followsTheContract("get", REQUEST, response);
    }

    @Test
    void aRequestOfSomebodyElseIsNotFound() throws Exception {
        when(getSeatRequest.getSeatRequest(any(), any())).thenThrow(new SeatRequestNotFoundException());

        MockHttpServletResponse response = perform(get(REQUEST, UUID.randomUUID()), guest());

        isAProblem(response, 404);
        followsTheContract("get", REQUEST, response);
    }

    @Test
    void withoutATokenNobodyFollowsARequest() throws Exception {
        MockHttpServletResponse response = perform(get(REQUEST, JOIN.id().value()), null);

        isAProblem(response, 401);
        followsTheContract("get", REQUEST, response);
        verifyNoInteractions(getSeatRequest);
    }
}
