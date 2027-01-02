package com.connectedgames.match.adapters.in.web;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.nimbusds.jwt.JWTClaimsSet;

import static com.connectedgames.match.adapters.in.web.StubUseCases.MATCH;
import static com.connectedgames.match.adapters.in.web.StubUseCases.VENUE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({MatchController.class, MonitoringController.class})
@Import({SecurityConfiguration.class, StubUseCases.class})
class TokenClaimsTest {

    @DynamicPropertySource
    static void keys(DynamicPropertyRegistry registry) {
        TestIdentity.trust(registry);
    }

    @Autowired
    private MockMvc mvc;

    private int statusWith(JWTClaimsSet.Builder claims) throws Exception {
        String token = TestIdentity.sign(claims.build(), TestIdentity.KEY);
        return mvc.perform(get("/matches/{id}", MATCH.value()).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void aTokenOfIdentityIsAccepted() throws Exception {
        mvc.perform(get("/matches/{id}", MATCH.value())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestIdentity.player()))
                .andExpect(status().isOk());
    }

    @Test
    void aTokenOfAnotherIssuerIsRefused() throws Exception {
        org.assertj.core.api.Assertions.assertThat(statusWith(TestIdentity.claims().issuer("someone-else")))
                .isEqualTo(401);
    }

    @Test
    void aTokenForAnotherAudienceIsRefused() throws Exception {
        org.assertj.core.api.Assertions.assertThat(statusWith(TestIdentity.claims().audience("someone-else")))
                .isEqualTo(401);
    }

    @Test
    void aTokenWithoutAudienceIsRefused() throws Exception {
        org.assertj.core.api.Assertions.assertThat(statusWith(TestIdentity.claims().audience((String) null)))
                .isEqualTo(401);
    }

    private int statusOf(String path, String token, Object... variables) throws Exception {
        return mvc.perform(get(path, variables).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void theVenueOfAManagerComesFromTheRolesOfTheToken() throws Exception {
        String manager = TestIdentity.manager(VENUE.value(), UUID.randomUUID());

        org.assertj.core.api.Assertions.assertThat(statusOf("/venues/{id}/hub", manager, VENUE.value())).isEqualTo(200);
        org.assertj.core.api.Assertions.assertThat(statusOf("/venues/{id}/tables/activity", manager, VENUE.value()))
                .isEqualTo(200);
        org.assertj.core.api.Assertions.assertThat(statusOf("/hubs", manager)).isEqualTo(403);
    }

    @Test
    void theManagerOfAnotherVenueIsForbidden() throws Exception {
        String manager = TestIdentity.manager(UUID.randomUUID(), UUID.randomUUID());

        org.assertj.core.api.Assertions.assertThat(statusOf("/venues/{id}/hub", manager, VENUE.value())).isEqualTo(403);
    }

    @Test
    void thePlatformAdminComesFromTheRolesOfTheToken() throws Exception {
        String admin = TestIdentity.platformAdmin();

        org.assertj.core.api.Assertions.assertThat(statusOf("/hubs", admin)).isEqualTo(200);
        org.assertj.core.api.Assertions.assertThat(statusOf("/venues/{id}/hub", admin, VENUE.value())).isEqualTo(200);
    }

    @Test
    void aPlayerIsNotAManager() throws Exception {
        org.assertj.core.api.Assertions.assertThat(statusOf("/venues/{id}/hub", TestIdentity.player(), VENUE.value()))
                .isEqualTo(403);
        org.assertj.core.api.Assertions.assertThat(statusOf("/hubs", TestIdentity.player())).isEqualTo(403);
    }
}
