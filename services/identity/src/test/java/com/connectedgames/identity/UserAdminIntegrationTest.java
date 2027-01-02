package com.connectedgames.identity;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "identity.catalog.url=http://localhost:1/api/catalog")
@ActiveProfiles("local")
class UserAdminIntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @Value("${local.server.port}")
    int port;

    private JsonNode login(String email) throws Exception {
        return json.readTree(send("POST", "/sessions",
                "{\"email\":\"" + email + "\",\"password\":\"password123\"}", null).body());
    }

    private String adminToken() throws Exception {
        return login("admin@connectedgames.example").get("accessToken").asString();
    }

    private JsonNode registerNewUser() throws Exception {
        String email = "new-" + UUID.randomUUID() + "@example.com";
        return json.readTree(send("POST", "/users",
                "{\"email\":\"" + email + "\",\"password\":\"password123\",\"displayName\":\"Nuovo Utente\"}", null).body());
    }

    private static List<String> rolesOf(String accessToken) throws Exception {
        String payload = new String(Base64.getUrlDecoder().decode(accessToken.split("\\.")[1]), StandardCharsets.UTF_8);
        List<String> roles = new ArrayList<>();
        JsonMapper.builder().build().readTree(payload).get("roles").forEach(role -> roles.add(role.get("role").asString()));
        return roles;
    }

    @Test
    void thePlatformAdminListsAndReadsTheUsers() throws Exception {
        HttpResponse<String> listed = send("GET", "/users?email=connectedgames&size=10", null, adminToken());

        assertThat(listed.statusCode()).isEqualTo(200);
        List<String> emails = new ArrayList<>();
        json.readTree(listed.body()).forEach(user -> emails.add(user.get("email").asString()));
        assertThat(emails).contains("admin@connectedgames.example", "giochi@connectedgames.example")
                .doesNotContain("giulia@example.com");
        String giulia = login("giulia@example.com").get("user").get("id").asString();
        assertThat(send("GET", "/users/" + giulia, null, adminToken()).statusCode()).isEqualTo(200);
        assertThat(send("GET", "/users/" + UUID.randomUUID(), null, adminToken()).statusCode()).isEqualTo(404);
    }

    @Test
    void onlyThePlatformAdminReadsTheUsers() throws Exception {
        String player = login("giulia@example.com").get("accessToken").asString();
        String manager = login("gestore@belvedere.example").get("accessToken").asString();
        String guest = json.readTree(send("POST", "/sessions/guest", "{\"nickname\":\"Bomber\"}", null).body())
                .get("accessToken").asString();

        assertThat(send("GET", "/users", null, player).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/users", null, manager).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/users", null, guest).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/users", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void aNewRoleReachesTheTokensOfTheUserAtItsNextRefresh() throws Exception {
        JsonNode registered = registerNewUser();
        String userId = registered.get("user").get("id").asString();
        assertThat(rolesOf(registered.get("accessToken").asString())).containsExactly("PLAYER");

        HttpResponse<String> changed = send("PUT", "/users/" + userId + "/roles",
                "{\"roles\":[{\"role\":\"PLAYER\"},{\"role\":\"GAME_ADMIN\"}]}", adminToken());
        assertThat(changed.statusCode()).isEqualTo(200);

        JsonNode refreshed = json.readTree(send("POST", "/sessions/refresh",
                "{\"refreshToken\":\"" + registered.get("refreshToken").asString() + "\"}", null).body());
        assertThat(rolesOf(refreshed.get("accessToken").asString())).containsExactly("PLAYER", "GAME_ADMIN");
    }

    @Test
    void badRolesAreABadRequestAndAVenueNeedsCatalog() throws Exception {
        String userId = registerNewUser().get("user").get("id").asString();
        String path = "/users/" + userId + "/roles";

        assertThat(send("PUT", path, "{\"roles\":[]}", adminToken()).statusCode()).isEqualTo(400);
        assertThat(send("PUT", path, "{\"roles\":[{\"role\":3}]}", adminToken()).statusCode()).isEqualTo(400);
        assertThat(send("PUT", path, "{\"roles\":[{\"role\":\"KING\"}]}", adminToken()).statusCode()).isEqualTo(400);
        assertThat(send("PUT", path, "[]", adminToken()).statusCode()).isEqualTo(400);
        HttpResponse<String> manager = send("PUT", path, "{\"roles\":[{\"role\":\"VENUE_MANAGER\",\"venueId\":\""
                + UUID.randomUUID() + "\"}]}", adminToken());
        assertThat(manager.statusCode()).isEqualTo(503);
        assertThat(manager.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    }

    @Test
    void theAdminCannotRemoveItsOwnAdminRole() throws Exception {
        String admin = login("admin@connectedgames.example").get("user").get("id").asString();

        assertThat(send("PUT", "/users/" + admin + "/roles", "{\"roles\":[{\"role\":\"PLAYER\"}]}", adminToken())
                .statusCode()).isEqualTo(409);
    }

    private HttpResponse<String> send(String method, String path, String body, String accessToken)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/identity" + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
