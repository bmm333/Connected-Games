package com.connectedgames.match.adapters.in.web;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MatchController.class)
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
}
