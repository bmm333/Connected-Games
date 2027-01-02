package com.connectedgames.identity.adapters.out.persistence;

import com.connectedgames.identity.TestcontainersConfiguration;
import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.device.PairingCode;
import com.connectedgames.identity.domain.device.Surface;
import com.connectedgames.identity.domain.session.Session;
import com.connectedgames.identity.domain.session.SessionId;
import com.connectedgames.identity.domain.session.SessionKind;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Devices, pairing codes and the sessions of a subject, on a real PostgreSQL migrated by Flyway. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, DevicePersistenceAdapter.class, PairingCodePersistenceAdapter.class,
        SessionPersistenceAdapter.class})
class DevicePersistenceAdaptersTest {

    private static final Instant NOW = Instant.parse("2026-11-18T20:00:00Z");

    @Autowired DevicePersistenceAdapter devices;
    @Autowired PairingCodePersistenceAdapter codes;
    @Autowired SessionPersistenceAdapter sessions;
    @Autowired TestEntityManager em;

    /** Writes to the database and empties the JPA cache, so the next read really hits the tables */
    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    private Device deviceAt(UUID tableId) {
        return Device.pair(new DeviceId(UUID.randomUUID()), UUID.randomUUID(), UUID.randomUUID(), tableId, Surface.KIOSK, NOW);
    }

    private Device deviceOf(UUID venueId, Instant pairedAt) {
        return Device.pair(new DeviceId(UUID.randomUUID()), venueId, UUID.randomUUID(), UUID.randomUUID(), Surface.KIOSK,
                pairedAt);
    }

    @Test
    void savesAndFindsADeviceByIdAndByTable() {
        Device device = deviceAt(UUID.randomUUID());

        devices.save(device);
        flushAndClear();

        assertThat(devices.findById(device.id())).contains(device);
        assertThat(devices.findByTableForUpdate(device.tableId(), Surface.KIOSK)).contains(device);
        assertThat(devices.findByTableForUpdate(UUID.randomUUID(), Surface.KIOSK)).isEmpty();
    }

    @Test
    void keepsWhenTheDeviceWasPairedAndLastSeen() {
        Device device = deviceAt(UUID.randomUUID()).seen(NOW.plus(Duration.ofMinutes(15)));

        devices.save(device);
        flushAndClear();

        Device found = devices.findById(device.id()).orElseThrow();
        assertThat(found.pairedAt()).isEqualTo(NOW);
        assertThat(found.lastSeenAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(devices.findByIdForUpdate(device.id())).contains(device);
        assertThat(devices.findByIdForUpdate(new DeviceId(UUID.randomUUID()))).isEmpty();
    }

    @Test
    void listsTheDevicesOfAVenueMostRecentlySeenFirst() {
        UUID venue = UUID.randomUUID();
        Device old = deviceOf(venue, NOW);
        Device recent = deviceOf(venue, NOW.plusSeconds(60));
        Device seenLast = deviceOf(venue, NOW.plusSeconds(30)).seen(NOW.plusSeconds(900));
        Device elsewhere = deviceOf(UUID.randomUUID(), NOW.plusSeconds(120));
        devices.save(old);
        devices.save(recent);
        devices.save(seenLast);
        devices.save(elsewhere);
        flushAndClear();

        assertThat(devices.findByVenue(venue)).containsExactly(seenLast, recent, old);
        assertThat(devices.findByVenue(UUID.randomUUID())).isEmpty();
    }

    @Test
    void markingADeviceSeenMovesItsLastSeenForwardOnly() {
        Device device = deviceAt(UUID.randomUUID());
        devices.save(device);
        flushAndClear();

        devices.markSeen(device.id(), NOW.plus(Duration.ofMinutes(15)));
        flushAndClear();
        assertThat(devices.findById(device.id()).orElseThrow().lastSeenAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));

        devices.markSeen(device.id(), NOW.plus(Duration.ofMinutes(5)));
        flushAndClear();
        Device found = devices.findById(device.id()).orElseThrow();
        assertThat(found.lastSeenAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(found.pairedAt()).isEqualTo(NOW);
    }

    @Test
    void markingSeenADeletedDeviceDoesNotBringItBack() {
        Device device = deviceAt(UUID.randomUUID());
        devices.save(device);
        flushAndClear();
        devices.delete(device.id());
        flushAndClear();

        devices.markSeen(device.id(), NOW.plus(Duration.ofMinutes(15)));
        flushAndClear();

        assertThat(devices.findById(device.id())).isEmpty();
        assertThat(devices.findByTableForUpdate(device.tableId(), Surface.KIOSK)).isEmpty();
    }

    @Test
    void theDatabaseItselfRefusesADeviceSeenBeforeItWasPaired() {
        assertThatThrownBy(() -> {
            em.getEntityManager().createNativeQuery("""
                    insert into device (id, venue_id, organization_id, table_id, surface, paired_at, last_seen_at)
                    values (gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 'KIOSK',
                            now(), now() - interval '1 minute')""").executeUpdate();
        }).isInstanceOf(PersistenceException.class);
    }

    @Test
    void aTableHasOneDisplayPerSurface() {
        UUID table = UUID.randomUUID();
        devices.save(deviceAt(table));
        flushAndClear();

        devices.save(deviceAt(table));

        assertThatThrownBy(this::flushAndClear).isInstanceOf(PersistenceException.class);
    }

    @Test
    void theTableIsFreeAsSoonAsTheOldDisplayIsDeleted() {
        UUID table = UUID.randomUUID();
        Device old = deviceAt(table);
        devices.save(old);
        flushAndClear();

        // delete and insert in the same transaction, as pairing does: the delete must reach the database first
        devices.delete(old.id());
        Device replacement = deviceAt(table);
        devices.save(replacement);
        flushAndClear();

        assertThat(devices.findById(old.id())).isEmpty();
        assertThat(devices.findByTableForUpdate(table, Surface.KIOSK)).contains(replacement);
    }

    @Test
    void savesAPairingCodeAndItsUse() {
        PairingCode code = PairingCode.issue("K7F2QX", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Surface.KIOSK, NOW);
        codes.save(code);
        flushAndClear();
        assertThat(codes.findByValueForUpdate("K7F2QX")).contains(code);

        PairingCode used = code.used(NOW.plusSeconds(5));
        codes.save(used);
        flushAndClear();

        assertThat(codes.findByValueForUpdate("K7F2QX")).contains(used);
        assertThat(codes.findByValueForUpdate("K7F2QX").orElseThrow().usedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void anUnknownCodeIsNotFound() {
        assertThat(codes.findByValueForUpdate("NOPE00")).isEmpty();
    }

    @Test
    void theSameCodeIsReplacedWhenItIsGivenAgain() {
        UUID venue = UUID.randomUUID();
        codes.save(PairingCode.issue("AAAAAA", venue, UUID.randomUUID(), UUID.randomUUID(), Surface.KIOSK, NOW).used(NOW));
        flushAndClear();

        PairingCode again = PairingCode.issue("AAAAAA", venue, UUID.randomUUID(), UUID.randomUUID(), Surface.KIOSK, NOW.plusSeconds(3600));
        codes.save(again);
        flushAndClear();

        assertThat(codes.findByValueForUpdate("AAAAAA")).contains(again);
    }

    @Test
    void theDatabaseItselfRefusesACodeThatIsNotSixCharacters() {
        assertThatThrownBy(() -> {
            em.getEntityManager().createNativeQuery("""
                    insert into pairing_code (code, venue_id, table_id, surface, expires_at)
                    values ('abc', gen_random_uuid(), gen_random_uuid(), 'KIOSK', now())""").executeUpdate();
        }).isInstanceOf(PersistenceException.class);
    }

    @Test
    void findsTheSessionsOfASubjectAndOnlyThose() {
        UUID subject = UUID.randomUUID();
        Session first = Session.start(new SessionId(UUID.randomUUID()), SessionKind.DEVICE, subject, NOW);
        Session second = Session.start(new SessionId(UUID.randomUUID()), SessionKind.DEVICE, subject, NOW.plusSeconds(60));
        Session other = Session.start(new SessionId(UUID.randomUUID()), SessionKind.DEVICE, UUID.randomUUID(), NOW);
        sessions.save(first);
        sessions.save(second);
        sessions.save(other);
        flushAndClear();

        assertThat(sessions.findBySubject(subject)).containsExactlyInAnyOrder(first, second);
        assertThat(sessions.findBySubject(UUID.randomUUID())).isEmpty();
    }
}
