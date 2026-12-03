package com.connectedgames.gateway;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class GatewayHarness {

    static final FakeService IDENTITY = new FakeService("identity");
    static final FakeService CATALOG = new FakeService("catalog");
    static final FakeService MATCH = new FakeService("match");
    static final FakeService TOURNAMENT = new FakeService("tournament");
    static final FakeService STATS = new FakeService("stats");
    static final Map<String, FakeService> SERVICES = Map.of("identity", IDENTITY, "catalog", CATALOG, "match", MATCH,
            "tournament", TOURNAMENT, "stats", STATS);

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        SERVICES.forEach((name, service) -> registry.add("gateway.services." + name, service::url));
        TestIdentity.trust(registry);
    }

    @Value("${local.server.port}")
    int port;

    final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void forget() {
        SERVICES.values().forEach(FakeService::reset);
    }

    HttpRequest.Builder request(String method, String path, String token, String body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        return request;
    }

    HttpResponse<String> send(String method, String path, String token) throws Exception {
        return send(method, path, token, null);
    }

    HttpResponse<String> send(String method, String path, String token, String body) throws Exception {
        return http.send(request(method, path, token, body).build(), HttpResponse.BodyHandlers.ofString());
    }

    static List<FakeService.Received> reached() {
        return SERVICES.values().stream().flatMap(service -> service.received().stream()).toList();
    }
}
