package com.connectedgames.match.application;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.connectedgames.match.application.port.in.Caller;
import com.connectedgames.match.application.port.in.TakeSeat;
import com.connectedgames.match.application.port.out.CommandNotSentException;
import com.connectedgames.match.application.port.out.SeatCommand;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.hub.HubState;
import com.connectedgames.match.domain.hub.HubStatus;
import com.connectedgames.match.domain.seat.DisplayName;
import com.connectedgames.match.domain.seat.JoinCode;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;
import com.connectedgames.match.domain.seat.SeatRequestKind;
import com.connectedgames.match.domain.seat.SeatRequestStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SeatServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-29T20:00:00Z");
    private static final UUID REQUEST = UUID.randomUUID();
    private static final VenueId VENUE = new VenueId(UUID.randomUUID());
    private static final TableId TABLE = new TableId(UUID.randomUUID());
    private static final String PLAYER = UUID.randomUUID().toString();
    private static final Caller GUEST = new Caller("GUEST", PLAYER);

    private final InMemorySeatRequestRepository requests = new InMemorySeatRequestRepository();
    private final InMemoryHubStates hubs = new InMemoryHubStates();
    private final FakeHubCommands commands = new FakeHubCommands(requests);
    private final SeatService service =
            new SeatService(requests, hubs, commands, Clock.fixed(NOW, ZoneOffset.UTC), () -> REQUEST);

    @BeforeEach
    void theHubIsOnline() {
        hubs.recordPresence(VENUE, true, NOW);
    }

    private static TakeSeat seat(String joinCode, String displayName) {
        return new TakeSeat(VENUE, TABLE, Side.BLUE, joinCode, displayName);
    }

    @Test
    void takingASeatSendsAJoinSideWithThePlayerOfTheToken() {
        service.takeSeat(GUEST, seat("k3v9x2", "  Anna  "));

        assertThat(commands.sent).containsExactly(new SeatCommand.JoinSide(new SeatRequestId(REQUEST), VENUE, TABLE,
                new PlayerId(PLAYER), Side.BLUE, new DisplayName("Anna"), new JoinCode("k3v9x2")));
    }

    @Test
    void takingASeatKeepsAPendingRequestWithTheIdOfTheCommand() {
        SeatRequest request = service.takeSeat(GUEST, seat("k3v9x2", "Anna"));

        assertThat(request.id().value()).isEqualTo(REQUEST);
        assertThat(request.kind()).isEqualTo(SeatRequestKind.JOIN);
        assertThat(request.side()).isEqualTo(Side.BLUE);
        assertThat(request.status()).isEqualTo(SeatRequestStatus.PENDING);
        assertThat(request.playerId()).isEqualTo(new PlayerId(PLAYER));
        assertThat(request.createdAt()).isEqualTo(NOW);
        assertThat(requests.findById(request.id())).contains(request);
        assertThat(commands.sent.getFirst().commandId()).isEqualTo(request.id());
    }

    @Test
    void theRequestIsSavedBeforeTheCommandLeaves() {
        service.takeSeat(GUEST, seat("k3v9x2", "Anna"));

        assertThat(commands.requestSavedWhenSent).containsExactly(true);
    }

    @Test
    void aUserTakesASeatToo() {
        service.takeSeat(new Caller("USER", PLAYER), seat("k3v9x2", "Anna"));

        assertThat(commands.sent).hasSize(1);
    }

    @Test
    void aDisplayCannotTakeASeat() {
        assertThatThrownBy(() -> service.takeSeat(new Caller("DEVICE", null), seat("k3v9x2", "Anna")))
                .isInstanceOf(NotAPlayerException.class);
        assertThat(requests.count()).isZero();
        assertThat(commands.sent).isEmpty();
    }

    @Test
    void aTokenWithoutPlayerCannotTakeASeat() {
        assertThatThrownBy(() -> service.takeSeat(new Caller("USER", null), seat("k3v9x2", "Anna")))
                .isInstanceOf(NotAPlayerException.class);
        assertThat(commands.sent).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "a234567890123456789012345678901234567890x", "An\u0000na", "An\nna"})
    void aDisplayNameThatIsNotValidIsABadRequest(String displayName) {
        assertThatThrownBy(() -> service.takeSeat(GUEST, seat("k3v9x2", displayName)))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(requests.count()).isZero();
        assertThat(commands.sent).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "k234567890123456789012345678901234567890123456789012345678901234x"})
    void aJoinCodeThatIsNotValidIsABadRequest(String joinCode) {
        assertThatThrownBy(() -> service.takeSeat(GUEST, seat(joinCode, "Anna")))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(commands.sent).isEmpty();
    }

    @Test
    void whenTheHubIsOfflineNothingIsKeptNorSent() {
        hubs.recordPresence(VENUE, false, NOW.plusSeconds(1));

        assertThatThrownBy(() -> service.takeSeat(GUEST, seat("k3v9x2", "Anna")))
                .isInstanceOf(HubOfflineException.class);
        assertThat(requests.count()).isZero();
        assertThat(commands.sent).isEmpty();
    }

    @Test
    void aHubNeverSeenIsOffline() {
        TakeSeat elsewhere = new TakeSeat(new VenueId(UUID.randomUUID()), TABLE, Side.RED, "k3v9x2", "Anna");

        assertThatThrownBy(() -> service.takeSeat(GUEST, elsewhere)).isInstanceOf(HubOfflineException.class);
    }

    @Test
    void aStatusWithoutPresenceDoesNotOpenTheSeats() {
        VenueId onlyStatus = new VenueId(UUID.randomUUID());
        hubs.recordStatus(onlyStatus, new HubStatus("1.4.0", List.of(TABLE), 0, true), NOW);
        TakeSeat there = new TakeSeat(onlyStatus, TABLE, Side.RED, "k3v9x2", "Anna");

        assertThatThrownBy(() -> service.takeSeat(GUEST, there)).isInstanceOf(HubOfflineException.class);
        assertThat(commands.sent).isEmpty();
    }

    @Test
    void aSilentHubRefusesTheSeats() {
        hubs.recordStatus(VENUE, new HubStatus("1.4.0", List.of(TABLE), 0, true),
                NOW.minus(HubState.MAX_SILENCE).minusMillis(1));

        assertThatThrownBy(() -> service.takeSeat(GUEST, seat("k3v9x2", "Anna")))
                .isInstanceOf(HubOfflineException.class);
        assertThatThrownBy(() -> service.leaveSeat(GUEST, VENUE, TABLE)).isInstanceOf(HubOfflineException.class);
        assertThat(requests.count()).isZero();
        assertThat(commands.sent).isEmpty();
    }

    @Test
    void aHubWhoseLastStatusIsAtMostThreeMinutesOldTakesTheSeats() {
        hubs.recordStatus(VENUE, new HubStatus("1.4.0", List.of(TABLE), 0, true), NOW.minus(HubState.MAX_SILENCE));

        service.takeSeat(GUEST, seat("k3v9x2", "Anna"));

        assertThat(commands.sent).hasSize(1);
    }

    @Test
    void whenTheCommandCannotLeaveTheCallerIsTold() {
        commands.broken = true;

        assertThatThrownBy(() -> service.takeSeat(GUEST, seat("k3v9x2", "Anna")))
                .isInstanceOf(CommandNotSentException.class);
    }

    @Test
    void leavingASeatSendsALeaveSideWithThePlayerOfTheToken() {
        SeatRequest request = service.leaveSeat(GUEST, VENUE, TABLE);

        assertThat(request.kind()).isEqualTo(SeatRequestKind.LEAVE);
        assertThat(request.side()).isNull();
        assertThat(request.status()).isEqualTo(SeatRequestStatus.PENDING);
        assertThat(requests.findById(request.id())).contains(request);
        assertThat(commands.sent).containsExactly(
                new SeatCommand.LeaveSide(request.id(), VENUE, TABLE, new PlayerId(PLAYER)));
        assertThat(commands.requestSavedWhenSent).containsExactly(true);
    }

    @Test
    void aDisplayCannotLeaveASeat() {
        assertThatThrownBy(() -> service.leaveSeat(new Caller("DEVICE", PLAYER), VENUE, TABLE))
                .isInstanceOf(NotAPlayerException.class);
        assertThat(commands.sent).isEmpty();
    }

    @Test
    void leavingWhenTheHubIsOfflineIsRefused() {
        hubs.recordPresence(VENUE, false, NOW.plusSeconds(1));

        assertThatThrownBy(() -> service.leaveSeat(GUEST, VENUE, TABLE)).isInstanceOf(HubOfflineException.class);
        assertThat(requests.count()).isZero();
        assertThat(commands.sent).isEmpty();
    }
}
