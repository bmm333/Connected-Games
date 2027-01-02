package com.connectedgames.identity;

import com.connectedgames.identity.application.port.in.Caller;
import com.connectedgames.identity.application.port.in.DeviceSession;
import com.connectedgames.identity.application.port.in.PairDeviceUseCase;
import com.connectedgames.identity.application.port.in.UnpairDeviceUseCase;
import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.Surface;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class PairedDevicesIntegrationTest {

    private static final String BELVEDERE = "b0000000-0000-4000-8000-000000000001";
    private static final String TRASTEVERE = "b0000000-0000-4000-8000-000000000003";
    private static final Caller PLATFORM_ADMIN = new Caller(Set.of(), true);

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @Value("${local.server.port}")
    int port;

    @Autowired TransactionTemplate transaction;
    @Autowired JdbcTemplate jdbc;
    @Autowired DeviceRepository devices;
    @Autowired PairDeviceUseCase pairDevice;
    @Autowired UnpairDeviceUseCase unpairDevice;

    private String loginAs(String email) throws Exception {
        HttpResponse<String> login = send("POST", "/sessions",
                "{\"email\":\"" + email + "\",\"password\":\"password123\"}", null);
        return json.readTree(login.body()).get("accessToken").asString();
    }

    private String belvedereManager() throws Exception {
        return loginAs("gestore@belvedere.example");
    }

    private String trastevereManager() throws Exception {
        return loginAs("gestore@trastevere.example");
    }

    private String platformAdmin() throws Exception {
        return loginAs("admin@connectedgames.example");
    }

    private String guest() throws Exception {
        return json.readTree(send("POST", "/sessions/guest", "{\"nickname\":\"Bomber\"}", null).body())
                .get("accessToken").asString();
    }

    private String codeFor(String venue, UUID table) throws Exception {
        HttpResponse<String> created = send("POST", "/devices/pairing-codes", "{\"venueId\":\"" + venue
                + "\",\"tableId\":\"" + table + "\",\"surface\":\"KIOSK\"}", belvedereManager());
        assertThat(created.statusCode()).isEqualTo(201);
        return json.readTree(created.body()).get("code").asString();
    }

    private HttpResponse<String> pair(String code) throws Exception {
        return send("POST", "/devices/pair", "{\"pairingCode\":\"" + code + "\",\"surface\":\"KIOSK\"}", null);
    }

    private JsonNode pairAt(String venue, UUID table) throws Exception {
        HttpResponse<String> paired = pair(codeFor(venue, table));
        assertThat(paired.statusCode()).isEqualTo(200);
        return json.readTree(paired.body());
    }

    private JsonNode pairAt(String venue) throws Exception {
        return pairAt(venue, UUID.randomUUID());
    }

    private static String deviceId(JsonNode session) {
        return session.get("device").get("id").asString();
    }

    private HttpResponse<String> listDevices(String venue, String token) throws Exception {
        return send("GET", "/venues/" + venue + "/devices", null, token);
    }

    private List<JsonNode> devicesOf(String venue) throws Exception {
        HttpResponse<String> listed = listDevices(venue, belvedereManager());
        assertThat(listed.statusCode()).isEqualTo(200);
        List<JsonNode> devices = new ArrayList<>();
        json.readTree(listed.body()).forEach(devices::add);
        return devices;
    }

    private List<String> idsOf(List<JsonNode> devices) {
        return devices.stream().map(device -> device.get("id").asString()).toList();
    }

    private JsonNode listed(String venue, String id) throws Exception {
        return devicesOf(venue).stream().filter(device -> device.get("id").asString().equals(id)).findFirst()
                .orElseThrow();
    }

    private HttpResponse<String> unpair(String id, String token) throws Exception {
        return send("DELETE", "/devices/" + id, null, token);
    }

    @Test
    void theManagerSeesTheDisplaysOfItsVenueMostRecentlySeenFirst() throws Exception {
        JsonNode first = pairAt(BELVEDERE);
        JsonNode second = pairAt(BELVEDERE);
        JsonNode elsewhere = pairAt(TRASTEVERE);
        assertThat(refresh(first.get("refreshToken").asString()).statusCode()).isEqualTo(200);

        List<String> ids = idsOf(devicesOf(BELVEDERE));

        assertThat(ids).contains(deviceId(first), deviceId(second)).doesNotContain(deviceId(elsewhere));
        assertThat(ids.indexOf(deviceId(first))).isLessThan(ids.indexOf(deviceId(second)));
        JsonNode device = listed(BELVEDERE, deviceId(second));
        assertThat(device.get("venueId").asString()).isEqualTo(BELVEDERE);
        assertThat(device.get("tableId").asString()).isEqualTo(second.get("device").get("tableId").asString());
        assertThat(device.get("surface").asString()).isEqualTo("KIOSK");
        assertThat(device.get("lastSeenAt").asString()).isEqualTo(device.get("pairedAt").asString());
        assertThat(device.has("organizationId")).isFalse();
    }

    @Test
    void theLastSeenOfADisplayMovesAtEveryRefresh() throws Exception {
        JsonNode session = pairAt(BELVEDERE);
        JsonNode paired = listed(BELVEDERE, deviceId(session));
        Instant pairedAt = Instant.parse(paired.get("pairedAt").asString());
        assertThat(Instant.parse(paired.get("lastSeenAt").asString())).isEqualTo(pairedAt);

        HttpResponse<String> refreshed = refresh(session.get("refreshToken").asString());
        assertThat(refreshed.statusCode()).isEqualTo(200);
        Instant firstRefresh = Instant.parse(listed(BELVEDERE, deviceId(session)).get("lastSeenAt").asString());
        refresh(json.readTree(refreshed.body()).get("refreshToken").asString());
        JsonNode seen = listed(BELVEDERE, deviceId(session));

        assertThat(firstRefresh).isAfter(pairedAt);
        assertThat(Instant.parse(seen.get("lastSeenAt").asString())).isAfter(firstRefresh);
        assertThat(Instant.parse(seen.get("pairedAt").asString())).isEqualTo(pairedAt);
    }

    @Test
    void onlyAManagerOfTheVenueOrThePlatformAdminListsItsDisplays() throws Exception {
        JsonNode display = pairAt(BELVEDERE);

        assertThat(listDevices(BELVEDERE, null).statusCode()).isEqualTo(401);
        assertThat(listDevices(BELVEDERE, loginAs("giulia@example.com")).statusCode()).isEqualTo(403);
        assertThat(listDevices(BELVEDERE, trastevereManager()).statusCode()).isEqualTo(403);
        assertThat(listDevices(BELVEDERE, guest()).statusCode()).isEqualTo(403);
        assertThat(listDevices(BELVEDERE, display.get("accessToken").asString()).statusCode()).isEqualTo(403);
        assertThat(listDevices(TRASTEVERE, trastevereManager()).statusCode()).isEqualTo(200);
        HttpResponse<String> forbidden = listDevices(BELVEDERE, trastevereManager());
        assertThat(forbidden.headers().firstValue("Content-Type")).hasValue("application/problem+json");

        HttpResponse<String> byAdmin = listDevices(BELVEDERE, platformAdmin());
        assertThat(byAdmin.statusCode()).isEqualTo(200);
        List<String> ids = new ArrayList<>();
        json.readTree(byAdmin.body()).forEach(device -> ids.add(device.get("id").asString()));
        assertThat(ids).contains(deviceId(display));
    }

    @Test
    void aVenueIdThatIsNotAUuidIs400() throws Exception {
        assertThat(listDevices("not-a-uuid", belvedereManager()).statusCode()).isEqualTo(400);
        assertThat(unpair("not-a-uuid", belvedereManager()).statusCode()).isEqualTo(400);
    }

    @Test
    void anUnpairedDisplayIsGoneAndCannotRefresh() throws Exception {
        JsonNode session = pairAt(BELVEDERE);
        String refreshToken = session.get("refreshToken").asString();

        HttpResponse<String> unpaired = unpair(deviceId(session), belvedereManager());

        assertThat(unpaired.statusCode()).isEqualTo(204);
        assertThat(idsOf(devicesOf(BELVEDERE))).doesNotContain(deviceId(session));
        assertThat(refresh(refreshToken).statusCode()).isEqualTo(401);
        HttpResponse<String> again = unpair(deviceId(session), belvedereManager());
        assertThat(again.statusCode()).isEqualTo(404);
        assertThat(again.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    }

    @Test
    void aRetryOfTheLastRefreshDoesNotBringBackAnUnpairedDisplay() throws Exception {
        JsonNode session = pairAt(BELVEDERE);
        String used = session.get("refreshToken").asString();
        String next = json.readTree(refresh(used).body()).get("refreshToken").asString();

        assertThat(unpair(deviceId(session), platformAdmin()).statusCode()).isEqualTo(204);

        assertThat(refresh(used).statusCode()).isEqualTo(401);
        assertThat(refresh(next).statusCode()).isEqualTo(401);
        assertThat(idsOf(devicesOf(BELVEDERE))).doesNotContain(deviceId(session));
    }

    @Test
    void onlyAManagerOfTheVenueOfTheDisplayOrThePlatformAdminUnpairsIt() throws Exception {
        JsonNode session = pairAt(BELVEDERE);
        String id = deviceId(session);

        assertThat(unpair(id, null).statusCode()).isEqualTo(401);
        assertThat(unpair(id, loginAs("giulia@example.com")).statusCode()).isEqualTo(403);
        assertThat(unpair(id, trastevereManager()).statusCode()).isEqualTo(403);
        assertThat(unpair(id, guest()).statusCode()).isEqualTo(403);
        assertThat(unpair(id, session.get("accessToken").asString()).statusCode()).isEqualTo(403);
        assertThat(idsOf(devicesOf(BELVEDERE))).contains(id);
        assertThat(refresh(session.get("refreshToken").asString()).statusCode()).isEqualTo(200);

        assertThat(unpair(id, platformAdmin()).statusCode()).isEqualTo(204);
    }

    @Test
    void theManagerOfTheVenueUnpairsItsOwnDisplays() throws Exception {
        JsonNode session = pairAt(TRASTEVERE);

        assertThat(unpair(deviceId(session), trastevereManager()).statusCode()).isEqualTo(204);
    }

    @Test
    void anUnknownDisplayIs404() throws Exception {
        HttpResponse<String> unknown = unpair(UUID.randomUUID().toString(), platformAdmin());

        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(unknown.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    }

    @Test
    void unpairingAndPairingTheSameTableAtTheSameTimeDoNotDeadlock() throws Exception {
        UUID table = UUID.randomUUID();
        JsonNode old = pairAt(BELVEDERE, table);
        DeviceId oldId = new DeviceId(UUID.fromString(deviceId(old)));
        String code = codeFor(BELVEDERE, table);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch pairingWaits = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> unpairing = pool.submit(() -> transaction.executeWithoutResult(status -> {
                devices.findByIdForUpdate(oldId).orElseThrow();
                locked.countDown();
                await(pairingWaits);
                unpairDevice.unpairDevice(PLATFORM_ADMIN, oldId);
            }));
            await(locked);
            Future<HttpResponse<String>> pairing = pool.submit(() -> pair(code));
            awaitATransactionWaitingForALock();
            pairingWaits.countDown();

            unpairing.get(30, TimeUnit.SECONDS);
            HttpResponse<String> paired = pairing.get(30, TimeUnit.SECONDS);

            assertThat(paired.statusCode()).isEqualTo(200);
            JsonNode replacement = json.readTree(paired.body());
            assertThat(idsOf(devicesOf(BELVEDERE))).contains(deviceId(replacement)).doesNotContain(deviceId(old));
            assertThat(refresh(old.get("refreshToken").asString()).statusCode()).isEqualTo(401);
            assertThat(refresh(replacement.get("refreshToken").asString()).statusCode()).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aDisplayUnpairedWhileItsTableIsPairedAgainIsAlreadyGone() throws Exception {
        UUID table = UUID.randomUUID();
        JsonNode old = pairAt(BELVEDERE, table);
        String code = codeFor(BELVEDERE, table);
        String manager = belvedereManager();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch unpairingWaits = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<DeviceSession> pairing = pool.submit(() -> transaction.execute(status -> {
                devices.findByTableForUpdate(table, Surface.KIOSK).orElseThrow();
                locked.countDown();
                await(unpairingWaits);
                return pairDevice.pairDevice(code, Surface.KIOSK);
            }));
            await(locked);
            Future<HttpResponse<String>> unpairing = pool.submit(() -> unpair(deviceId(old), manager));
            awaitATransactionWaitingForALock();
            unpairingWaits.countDown();

            DeviceSession replacement = pairing.get(30, TimeUnit.SECONDS);
            HttpResponse<String> unpaired = unpairing.get(30, TimeUnit.SECONDS);

            assertThat(unpaired.statusCode()).isEqualTo(404);
            assertThat(idsOf(devicesOf(BELVEDERE))).contains(replacement.device().id().value().toString())
                    .doesNotContain(deviceId(old));
            assertThat(refresh(old.get("refreshToken").asString()).statusCode()).isEqualTo(401);
            assertThat(refresh(replacement.session().refreshToken()).statusCode()).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
    }

    private void awaitATransactionWaitingForALock() throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(10);
        while (jdbc.queryForObject("select count(*) from pg_stat_activity where datname = current_database()"
                + " and wait_event_type = 'Lock'", Integer.class) == 0) {
            assertThat(Instant.now()).isBefore(deadline);
            Thread.sleep(20);
        }
    }

    private HttpResponse<String> refresh(String refreshToken) throws IOException, InterruptedException {
        return send("POST", "/sessions/refresh", "{\"refreshToken\":\"" + refreshToken + "\"}", null);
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
