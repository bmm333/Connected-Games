package com.connectedgames.identity.application;

import com.connectedgames.identity.application.port.in.Caller;
import com.connectedgames.identity.application.port.in.DeviceSession;
import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.PairingCode;
import com.connectedgames.identity.domain.device.Surface;
import com.connectedgames.identity.domain.session.Session;
import com.connectedgames.identity.domain.session.SessionId;
import com.connectedgames.identity.domain.session.SessionKind;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceManagementServicesTest {

    private static final Instant NOW = Instant.parse("2026-12-30T20:00:00Z");
    private static final UUID BELVEDERE = UUID.randomUUID();
    private static final UUID TRASTEVERE = UUID.randomUUID();
    private static final UUID GROUP = UUID.randomUUID();

    private static final Caller BELVEDERE_MANAGER = new Caller(Set.of(BELVEDERE), false);
    private static final Caller TRASTEVERE_MANAGER = new Caller(Set.of(TRASTEVERE), false);
    private static final Caller PLATFORM_ADMIN = new Caller(Set.of(), true);
    private static final Caller PLAYER = new Caller(Set.of(), false);

    private final TestClock clock = new TestClock(NOW);
    private final InMemoryPairingCodeRepository codes = new InMemoryPairingCodeRepository();
    private final InMemoryDeviceRepository devices = new InMemoryDeviceRepository();
    private final InMemorySessionRepository sessions = new InMemorySessionRepository();
    private final InMemoryRefreshTokenRepository refreshTokens = new InMemoryRefreshTokenRepository();
    private final FakeRefreshTokenGenerator tokenGenerator = new FakeRefreshTokenGenerator();
    private final SessionTokens tokens = new SessionTokens(refreshTokens, tokenGenerator, new FakeAccessTokenIssuer());

    private final PairDeviceService pair = new PairDeviceService(codes, devices, sessions, tokens, clock);
    private final RefreshSessionService refresh = new RefreshSessionService(refreshTokens, tokenGenerator, sessions,
            new InMemoryGuestRepository(), new InMemoryUserRepository(), devices, tokens, clock);
    private final ListVenueDevicesService list = new ListVenueDevicesService(devices);
    private final UnpairDeviceService unpair = new UnpairDeviceService(devices, sessions, clock);

    private int nextCode;

    private DeviceSession pairAt(UUID venue) {
        String code = "CODE%02d".formatted(nextCode++);
        codes.save(PairingCode.issue(code, venue, GROUP, UUID.randomUUID(), Surface.KIOSK, clock.instant()));
        return pair.pairDevice(code, Surface.KIOSK);
    }

    @Test
    void theManagerSeesTheDisplaysOfItsVenueMostRecentlySeenFirst() {
        DeviceSession first = pairAt(BELVEDERE);
        clock.advance(Duration.ofMinutes(1));
        DeviceSession second = pairAt(BELVEDERE);
        pairAt(TRASTEVERE);
        clock.advance(Duration.ofMinutes(15));
        refresh.refreshSession(first.session().refreshToken());

        assertThat(list.listVenueDevices(BELVEDERE_MANAGER, BELVEDERE)).extracting(Device::id)
                .containsExactly(first.device().id(), second.device().id());
        assertThat(list.listVenueDevices(BELVEDERE_MANAGER, BELVEDERE).getFirst().lastSeenAt())
                .isEqualTo(clock.instant());
    }

    @Test
    void thePlatformAdminSeesTheDisplaysOfEveryVenue() {
        DeviceSession belvedere = pairAt(BELVEDERE);
        DeviceSession trastevere = pairAt(TRASTEVERE);

        assertThat(list.listVenueDevices(PLATFORM_ADMIN, BELVEDERE)).containsExactly(belvedere.device());
        assertThat(list.listVenueDevices(PLATFORM_ADMIN, TRASTEVERE)).containsExactly(trastevere.device());
    }

    @Test
    void aVenueWithoutDisplaysHasAnEmptyList() {
        assertThat(list.listVenueDevices(BELVEDERE_MANAGER, BELVEDERE)).isEmpty();
    }

    @Test
    void onlyAManagerOfTheVenueOrThePlatformAdminSeesItsDisplays() {
        pairAt(BELVEDERE);

        assertThatThrownBy(() -> list.listVenueDevices(TRASTEVERE_MANAGER, BELVEDERE))
                .isInstanceOf(NotVenueManagerException.class);
        assertThatThrownBy(() -> list.listVenueDevices(PLAYER, BELVEDERE))
                .isInstanceOf(NotVenueManagerException.class);
    }

    @Test
    void unpairingRemovesTheDisplayAndRevokesItsSessions() {
        DeviceSession paired = pairAt(BELVEDERE);
        Session older = Session.start(new SessionId(UUID.randomUUID()), SessionKind.DEVICE,
                paired.device().id().value(), NOW);
        sessions.save(older);
        clock.advance(Duration.ofMinutes(3));

        unpair.unpairDevice(BELVEDERE_MANAGER, paired.device().id());

        assertThat(devices.findById(paired.device().id())).isEmpty();
        assertThat(sessions.findById(paired.session().id()).orElseThrow().revokedAt()).isEqualTo(clock.instant());
        assertThat(sessions.findById(older.id()).orElseThrow().revokedAt()).isEqualTo(clock.instant());
        assertThat(list.listVenueDevices(BELVEDERE_MANAGER, BELVEDERE)).isEmpty();
    }

    @Test
    void anUnpairedDisplayCannotRefresh() {
        DeviceSession paired = pairAt(BELVEDERE);
        String refreshToken = refresh.refreshSession(paired.session().refreshToken()).session().refreshToken();

        unpair.unpairDevice(BELVEDERE_MANAGER, paired.device().id());

        assertThatThrownBy(() -> refresh.refreshSession(refreshToken)).isInstanceOf(InvalidRefreshTokenException.class);
        assertThat(devices.findById(paired.device().id())).isEmpty();
    }

    @Test
    void unpairingDuringARefreshIsNotUndone() {
        DeviceSession paired = pairAt(BELVEDERE);
        sessions.afterNextRead(() -> unpair.unpairDevice(BELVEDERE_MANAGER, paired.device().id()));

        assertThatThrownBy(() -> refresh.refreshSession(paired.session().refreshToken()))
                .isInstanceOf(InvalidRefreshTokenException.class);

        assertThat(devices.findById(paired.device().id())).isEmpty();
        assertThat(sessions.findById(paired.session().id()).orElseThrow().revokedAt()).isEqualTo(NOW);
    }

    @Test
    void theOtherDisplaysOfTheVenueKeepTheirSessions() {
        DeviceSession removed = pairAt(BELVEDERE);
        DeviceSession kept = pairAt(BELVEDERE);

        unpair.unpairDevice(BELVEDERE_MANAGER, removed.device().id());

        assertThat(list.listVenueDevices(BELVEDERE_MANAGER, BELVEDERE)).containsExactly(kept.device());
        assertThat(refresh.refreshSession(kept.session().refreshToken())).isInstanceOf(DeviceSession.class);
    }

    @Test
    void thePlatformAdminUnpairsTheDisplayOfAnyVenue() {
        DeviceSession paired = pairAt(TRASTEVERE);

        unpair.unpairDevice(PLATFORM_ADMIN, paired.device().id());

        assertThat(devices.findById(paired.device().id())).isEmpty();
    }

    @Test
    void onlyAManagerOfTheVenueOfTheDisplayOrThePlatformAdminUnpairsIt() {
        DeviceSession paired = pairAt(BELVEDERE);

        assertThatThrownBy(() -> unpair.unpairDevice(TRASTEVERE_MANAGER, paired.device().id()))
                .isInstanceOf(NotVenueManagerException.class);
        assertThatThrownBy(() -> unpair.unpairDevice(PLAYER, paired.device().id()))
                .isInstanceOf(NotVenueManagerException.class);

        assertThat(devices.findById(paired.device().id())).isPresent();
        assertThat(sessions.findById(paired.session().id()).orElseThrow().revokedAt()).isNull();
    }

    @Test
    void anUnknownDisplayIsNotFound() {
        DeviceId unknown = new DeviceId(UUID.randomUUID());

        assertThatThrownBy(() -> unpair.unpairDevice(PLATFORM_ADMIN, unknown))
                .isInstanceOf(DeviceNotFoundException.class)
                .hasMessageContaining(unknown.value().toString());
    }

    @Test
    void aDisplayUnpairedTwiceIsNotFoundTheSecondTime() {
        DeviceSession paired = pairAt(BELVEDERE);
        unpair.unpairDevice(BELVEDERE_MANAGER, paired.device().id());

        assertThatThrownBy(() -> unpair.unpairDevice(BELVEDERE_MANAGER, paired.device().id()))
                .isInstanceOf(DeviceNotFoundException.class);
    }
}
