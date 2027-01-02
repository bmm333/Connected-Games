package com.connectedgames.match.adapters.in.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.connectedgames.match.adapters.in.web.StubUseCases.MATCH;
import static com.connectedgames.match.adapters.in.web.StubUseCases.TABLE;
import static com.connectedgames.match.adapters.in.web.StubUseCases.VENUE;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The access rules of contracts/openapi/match.yaml: reading is public, anything else needs a token. */
@WebMvcTest({MatchController.class, LiveController.class, SeatController.class, MonitoringController.class})
@Import({SecurityConfiguration.class, StubUseCases.class, TableStreams.class})
class SecurityConfigurationTest {

    @Autowired MockMvc mvc;

    @Test
    void theCurrentMatchIsPublic() throws Exception {
        mvc.perform(get("/tables/{id}/current-match", TABLE.value())).andExpect(status().isOk());
    }

    @Test
    void theLiveStreamOfATableIsPublic() throws Exception {
        mvc.perform(get("/tables/{id}/live", TABLE.value()).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted());
    }

    @Test
    void aMatchAndItsTimelineArePublic() throws Exception {
        mvc.perform(get("/matches/{id}", MATCH.value())).andExpect(status().isOk());
        mvc.perform(get("/matches/{id}/timeline", MATCH.value())).andExpect(status().isOk());
    }

    @Test
    void onlyReadingIsPublic() throws Exception {
        mvc.perform(post("/matches/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void anythingElseNeedsAToken() throws Exception {
        mvc.perform(get("/venues/{id}/matches", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theSeatsNeedAToken() throws Exception {
        mvc.perform(post("/tables/{id}/seats", TABLE.value()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"venueId":"%s","side":"RED","joinCode":"k3v9x2","displayName":"Anna"}"""
                        .formatted(UUID.randomUUID())))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/tables/{id}/seats/mine", TABLE.value()).param("venueId", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/seat-requests/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aPlayerWithATokenReachesTheSeats() throws Exception {
        var guest = jwt().jwt(token -> token.claim("kind", "GUEST").claim("playerId", "player-1"));

        mvc.perform(post("/tables/{id}/seats", TABLE.value()).with(guest).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"venueId":"%s","side":"RED","joinCode":"k3v9x2","displayName":"Anna"}"""
                        .formatted(UUID.randomUUID())))
                .andExpect(status().isAccepted());
        mvc.perform(delete("/tables/{id}/seats/mine", TABLE.value()).with(guest)
                        .param("venueId", UUID.randomUUID().toString()))
                .andExpect(status().isAccepted());
        mvc.perform(get("/seat-requests/{id}", UUID.randomUUID()).with(guest))
                .andExpect(status().isOk());
    }

    @Test
    void theMonitoringNeedsAToken() throws Exception {
        mvc.perform(get("/venues/{id}/hub", VENUE.value())).andExpect(status().isUnauthorized());
        mvc.perform(get("/venues/{id}/tables/activity", VENUE.value())).andExpect(status().isUnauthorized());
        mvc.perform(get("/hubs")).andExpect(status().isUnauthorized());
    }

    @Test
    void thePlatformAdminWithATokenReachesTheMonitoring() throws Exception {
        var admin = jwt().jwt(token -> token.claim("roles", List.of(Map.of("role", "PLATFORM_ADMIN"))));

        mvc.perform(get("/venues/{id}/hub", VENUE.value()).with(admin)).andExpect(status().isOk());
        mvc.perform(get("/venues/{id}/tables/activity", VENUE.value()).with(admin)).andExpect(status().isOk());
        mvc.perform(get("/hubs").with(admin)).andExpect(status().isOk());
    }
}
