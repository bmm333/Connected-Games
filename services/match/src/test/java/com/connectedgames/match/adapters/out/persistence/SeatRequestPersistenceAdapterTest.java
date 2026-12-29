package com.connectedgames.match.adapters.out.persistence;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.connectedgames.match.TestcontainersConfiguration;
import com.connectedgames.match.domain.PlayerId;
import com.connectedgames.match.domain.Side;
import com.connectedgames.match.domain.TableId;
import com.connectedgames.match.domain.VenueId;
import com.connectedgames.match.domain.seat.RefusalReason;
import com.connectedgames.match.domain.seat.SeatRequest;
import com.connectedgames.match.domain.seat.SeatRequestId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, SeatRequestPersistenceAdapter.class})
class SeatRequestPersistenceAdapterTest {

    private static final Instant CREATED = Instant.parse("2026-12-29T20:00:00Z");

    @Autowired SeatRequestPersistenceAdapter requests;
    @Autowired TestEntityManager em;
    @Autowired JdbcTemplate jdbc;

    private static SeatRequest join() {
        return SeatRequest.join(new SeatRequestId(UUID.randomUUID()), new VenueId(UUID.randomUUID()),
                new TableId(UUID.randomUUID()), new PlayerId(UUID.randomUUID().toString()), Side.RED, CREATED);
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    @Test
    void savesAndLoadsAJoinWithEveryField() {
        SeatRequest join = join();
        requests.save(join);
        flushAndClear();

        assertThat(requests.findById(join.id())).contains(join);
    }

    @Test
    void savesAndLoadsALeaveWithoutSide() {
        SeatRequest leave = SeatRequest.leave(new SeatRequestId(UUID.randomUUID()), new VenueId(UUID.randomUUID()),
                new TableId(UUID.randomUUID()), new PlayerId("player-1"), CREATED);
        requests.save(leave);
        flushAndClear();

        assertThat(requests.findById(leave.id())).contains(leave);
    }

    @Test
    void theAnswerReplacesThePendingRequest() {
        SeatRequest join = join();
        requests.save(join);
        flushAndClear();

        SeatRequest refused = join.refuse(RefusalReason.SIDE_TAKEN);
        requests.save(refused);
        flushAndClear();

        assertThat(requests.findById(join.id())).contains(refused);
        assertThat(jdbc.queryForObject("select count(*) from match.seat_request where id = ?", Integer.class,
                join.id().value())).isEqualTo(1);
    }

    @Test
    void anUnknownRequestIsEmpty() {
        assertThat(requests.findById(new SeatRequestId(UUID.randomUUID()))).isEmpty();
    }

    @Test
    void theDatabaseRefusesAJoinWithoutSide() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into match.seat_request (id, venue_id, table_id, player_id, kind, side, status, created_at)
                values (?, ?, ?, 'player-1', 'JOIN', null, 'PENDING', now())""",
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDatabaseRefusesARefusalWithoutReason() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into match.seat_request (id, venue_id, table_id, player_id, kind, side, status, created_at)
                values (?, ?, ?, 'player-1', 'JOIN', 'RED', 'REFUSED', now())""",
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
