package com.connectedgames.match.adapters.in.web;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.connectedgames.match.application.HubStateNotFoundException;
import com.connectedgames.match.application.NotAManagerException;
import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.in.GetHubStateUseCase;
import com.connectedgames.match.application.port.in.GetTablesActivityUseCase;
import com.connectedgames.match.application.port.in.ListHubStatesUseCase;
import com.connectedgames.match.domain.MatchId;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;
import com.connectedgames.match.domain.match.TableActivity;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@WebMvcTest(MonitoringController.class)
@Import(SecurityConfiguration.class)
class MonitoringControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String HUB = "/venues/{venueId}/hub";
    private static final String ACTIVITY = "/venues/{venueId}/tables/activity";
    private static final String HUBS = "/hubs";
    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final String PLAYER = UUID.randomUUID().toString();
    private static final Instant SINCE = Instant.parse("2026-12-30T20:00:00Z");
    private static final Instant LAST_STATUS = Instant.parse("2026-12-30T20:41:07.250Z");
    private static final TableId TABLE_A = new TableId(UUID.randomUUID());
    private static final TableId TABLE_B = new TableId(UUID.randomUUID());
    private static final HubState ONLINE = new HubState(VENUE, true, SINCE, LAST_STATUS,
            new HubStatus("1.4.0", List.of(TABLE_A, TABLE_B), 12, false));
    private static final HubState NO_STATUS = new HubState(new VenueId(UUID.randomUUID()), false, SINCE, null, null);

    @Autowired MockMvc mvc;
    @MockitoBean GetHubStateUseCase getHubState;
    @MockitoBean GetTablesActivityUseCase getTablesActivity;
    @MockitoBean ListHubStatesUseCase listHubStates;

    private static RequestPostProcessor manager() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", PLAYER)
                .claim("roles", List.of(Map.of("role", "VENUE_MANAGER", "venueId", VENUE.value().toString(),
                        "organizationId", ORGANIZATION.toString()))));
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", PLAYER)
                .claim("roles", List.of(Map.of("role", "PLATFORM_ADMIN"))));
    }

    private static RequestPostProcessor player() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", PLAYER)
                .claim("roles", List.of(Map.of("role", "PLAYER"))));
    }

    private MockHttpServletResponse perform(String path, RequestPostProcessor token, Object... variables)
            throws Exception {
        var request = get(path, variables);
        if (token != null) {
            request.with(token);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private static void followsTheContract(String path, MockHttpServletResponse response) throws Exception {
        assertThat(CONTRACT.validateResponse("get", path, response.getStatus(), response.getContentAsString()))
                .isEmpty();
    }

    private static void isAProblem(MockHttpServletResponse response, int status) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    private static JsonNode body(MockHttpServletResponse response) throws Exception {
        return JSON.readTree(response.getContentAsString());
    }

    @Test
    void theManagerReadsTheHubOfItsVenue() throws Exception {
        when(getHubState.getHubState(any(), any())).thenReturn(ONLINE);

        MockHttpServletResponse response = perform(HUB, manager(), VENUE.value());

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode hub = body(response);
        assertThat(hub.get("venueId").asString()).isEqualTo(VENUE.value().toString());
        assertThat(hub.get("online").booleanValue()).isTrue();
        assertThat(hub.get("since").asString()).isEqualTo("2026-12-30T20:00:00Z");
        assertThat(hub.get("lastStatusAt").asString()).isEqualTo("2026-12-30T20:41:07.250Z");
        assertThat(hub.get("version").asString()).isEqualTo("1.4.0");
        assertThat(hub.get("tables").get(0).asString()).isEqualTo(TABLE_A.value().toString());
        assertThat(hub.get("tables").get(1).asString()).isEqualTo(TABLE_B.value().toString());
        assertThat(hub.get("pendingEvents").asLong()).isEqualTo(12);
        assertThat(hub.get("localBroker").booleanValue()).isFalse();
        followsTheContract(HUB, response);
    }

    @Test
    void theUseCaseGetsTheRolesOfTheToken() throws Exception {
        when(getHubState.getHubState(any(), any())).thenReturn(ONLINE);

        perform(HUB, manager(), VENUE.value());

        verify(getHubState).getHubState(new Caller("USER", PLAYER, Set.of(VENUE), false), VENUE);
    }

    @Test
    void aHubWithoutStatusHasOnlyItsPresence() throws Exception {
        when(getHubState.getHubState(any(), any())).thenReturn(NO_STATUS);

        MockHttpServletResponse response = perform(HUB, admin(), NO_STATUS.venueId().value());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(body(response).propertyNames()).containsExactlyInAnyOrder("venueId", "online", "since");
        followsTheContract(HUB, response);
        verify(getHubState).getHubState(new Caller("USER", PLAYER, Set.of(), true), NO_STATUS.venueId());
    }

    @Test
    void aHubThatNeverConnectedIsNotFound() throws Exception {
        when(getHubState.getHubState(any(), any())).thenThrow(new HubStateNotFoundException());

        MockHttpServletResponse response = perform(HUB, manager(), VENUE.value());

        isAProblem(response, 404);
        followsTheContract(HUB, response);
    }

    @Test
    void whoIsNotAManagerOfTheVenueIsForbidden() throws Exception {
        when(getHubState.getHubState(any(), any())).thenThrow(new NotAManagerException());
        when(getTablesActivity.getTablesActivity(any(), any())).thenThrow(new NotAManagerException());
        when(listHubStates.listHubStates(any())).thenThrow(new NotAManagerException());

        MockHttpServletResponse hub = perform(HUB, player(), VENUE.value());
        MockHttpServletResponse activity = perform(ACTIVITY, player(), VENUE.value());
        MockHttpServletResponse hubs = perform(HUBS, manager());

        isAProblem(hub, 403);
        followsTheContract(HUB, hub);
        isAProblem(activity, 403);
        followsTheContract(ACTIVITY, activity);
        isAProblem(hubs, 403);
        followsTheContract(HUBS, hubs);
    }

    @Test
    void withoutATokenNobodyReadsTheMonitoring() throws Exception {
        MockHttpServletResponse hub = perform(HUB, null, VENUE.value());
        MockHttpServletResponse activity = perform(ACTIVITY, null, VENUE.value());
        MockHttpServletResponse hubs = perform(HUBS, null);

        isAProblem(hub, 401);
        followsTheContract(HUB, hub);
        isAProblem(activity, 401);
        followsTheContract(ACTIVITY, activity);
        isAProblem(hubs, 401);
        followsTheContract(HUBS, hubs);
        verifyNoInteractions(getHubState, getTablesActivity, listHubStates);
    }

    @Test
    void aVenueIdThatIsNotAUuidIsABadRequest() throws Exception {
        isAProblem(perform(HUB, manager(), "venue-5"), 400);
        isAProblem(perform(ACTIVITY, manager(), "venue-5"), 400);
        verifyNoInteractions(getHubState, getTablesActivity);
    }

    @Test
    void theManagerReadsTheActivityOfTheTables() throws Exception {
        MatchId match = new MatchId(UUID.randomUUID());
        when(getTablesActivity.getTablesActivity(any(), any())).thenReturn(List.of(
                new TableActivity(TABLE_A, LAST_STATUS, match), new TableActivity(TABLE_B, SINCE, null)));

        MockHttpServletResponse response = perform(ACTIVITY, manager(), VENUE.value());

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode tables = body(response);
        assertThat(tables).hasSize(2);
        assertThat(tables.get(0).get("tableId").asString()).isEqualTo(TABLE_A.value().toString());
        assertThat(tables.get(0).get("lastEventAt").asString()).isEqualTo("2026-12-30T20:41:07.250Z");
        assertThat(tables.get(0).get("currentMatchId").asString()).isEqualTo(match.value().toString());
        assertThat(tables.get(1).propertyNames()).containsExactlyInAnyOrder("tableId", "lastEventAt");
        followsTheContract(ACTIVITY, response);
        verify(getTablesActivity).getTablesActivity(new Caller("USER", PLAYER, Set.of(VENUE), false), VENUE);
    }

    @Test
    void aVenueWithoutEventsHasNoActivity() throws Exception {
        when(getTablesActivity.getTablesActivity(any(), any())).thenReturn(List.of());

        MockHttpServletResponse response = perform(ACTIVITY, manager(), VENUE.value());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("[]");
        followsTheContract(ACTIVITY, response);
    }

    @Test
    void thePlatformAdminListsTheHubsInTheOrderOfTheUseCase() throws Exception {
        when(listHubStates.listHubStates(any())).thenReturn(List.of(NO_STATUS, ONLINE));

        MockHttpServletResponse response = perform(HUBS, admin());

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode hubs = body(response);
        assertThat(hubs.get(0).get("venueId").asString()).isEqualTo(NO_STATUS.venueId().value().toString());
        assertThat(hubs.get(1).get("venueId").asString()).isEqualTo(VENUE.value().toString());
        followsTheContract(HUBS, response);
        verify(listHubStates).listHubStates(new Caller("USER", PLAYER, Set.of(), true));
    }

    @Test
    void rolesThatAreNotOfTheContractGiveNoRights() throws Exception {
        when(listHubStates.listHubStates(any())).thenReturn(List.of());

        perform(HUBS, jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", PLAYER)
                .claim("roles", List.of("PLATFORM_ADMIN", Map.of("role", "VENUE_MANAGER", "venueId", "venue-5"),
                        Map.of("role", "VENUE_MANAGER"), Map.of("role", "platform_admin")))));
        perform(HUBS, jwt().jwt(token -> token.claim("kind", "USER").claim("playerId", PLAYER)
                .claim("roles", "PLATFORM_ADMIN")));

        verify(listHubStates, times(2))
                .listHubStates(new Caller("USER", PLAYER, Set.of(), false));
    }
}
