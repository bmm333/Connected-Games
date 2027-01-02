package com.connectedgames.tournament.application;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.TableId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.match.MatchTable;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.standing.ScoringPolicy;
import com.connectedgames.tournament.domain.tournament.FormatSpec;
import com.connectedgames.tournament.domain.tournament.RoundRobinSpec;
import com.connectedgames.tournament.domain.tournament.Seeding;
import com.connectedgames.tournament.domain.tournament.SingleEliminationSpec;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentSetup;

public final class AppFixtures {

    public static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    public static final OrganizationId ORG_A = new OrganizationId(new UUID(10, 1));
    public static final OrganizationId ORG_B = new OrganizationId(new UUID(10, 2));
    public static final OrganizationId ORG_C = new OrganizationId(new UUID(10, 3));
    public static final GameTypeId CHESS = new GameTypeId(new UUID(11, 1));
    public static final GameTypeId FOOSBALL = new GameTypeId(new UUID(11, 2));
    public static final GameTypeId UNKNOWN_GAME = new GameTypeId(new UUID(11, 9));
    public static final VenueId VENUE = new VenueId(new UUID(12, 1));
    public static final VenueId VENUE_A2 = new VenueId(new UUID(12, 2));
    public static final VenueId VENUE_B = new VenueId(new UUID(12, 3));
    public static final TableId TABLE = new TableId(new UUID(14, 1));
    public static final TableId FOOSBALL_TABLE = new TableId(new UUID(14, 2));
    public static final TableId TABLE_A2 = new TableId(new UUID(14, 3));
    public static final TableId TABLE_B = new TableId(new UUID(14, 4));

    public static final Caller MANAGER_A = new Caller(Map.of(VENUE, ORG_A), false, null);
    public static final Caller MANAGER_A2 = new Caller(Map.of(VENUE_A2, ORG_A), false, null);
    public static final Caller MANAGER_B = new Caller(Map.of(VENUE_B, ORG_B), false, null);
    public static final Caller NOBODY = new Caller(Map.of(), false, null);
    public static final Caller ADMIN = new Caller(Map.of(), true, null);

    private AppFixtures() {
    }

    public static Set<VenueId> venuesOf(OrganizationId organization) {
        return organization.equals(ORG_A) ? Set.of(VENUE) : organization.equals(ORG_B) ? Set.of(VENUE_B) : Set.of();
    }

    public static Optional<OrganizationId> ownerOf(VenueId venue) {
        if (venue.equals(VENUE) || venue.equals(VENUE_A2)) {
            return Optional.of(ORG_A);
        }
        return venue.equals(VENUE_B) ? Optional.of(ORG_B) : Optional.empty();
    }

    public static Optional<GameTypeId> gameOf(VenueId venue, TableId table) {
        if (venue.equals(VENUE) && table.equals(TABLE)) {
            return Optional.of(CHESS);
        }
        if (venue.equals(VENUE) && table.equals(FOOSBALL_TABLE)) {
            return Optional.of(FOOSBALL);
        }
        if (venue.equals(VENUE_A2) && table.equals(TABLE_A2) || venue.equals(VENUE_B) && table.equals(TABLE_B)) {
            return Optional.of(CHESS);
        }
        return Optional.empty();
    }

    public static MatchTable tableFor(GameTypeId game) {
        return new MatchTable(VENUE, game.equals(FOOSBALL) ? FOOSBALL_TABLE : TABLE);
    }

    public static PlayerId player(int index) {
        return new PlayerId(new UUID(2, index));
    }

    public static Caller playerCaller(int index) {
        return new Caller(Map.of(), false, player(index));
    }

    public static Member member(int index) {
        return new Member(player(index), "Player " + index);
    }

    public static ParticipantId participant(int index) {
        return new ParticipantId(player(index).value().toString());
    }

    public static FormatSpec elimination(Seeding seeding, boolean thirdPlace) {
        return new SingleEliminationSpec(seeding, thirdPlace);
    }

    public static TournamentSetup setup(GameTypeId game) {
        return new TournamentSetup(game, game.equals(FOOSBALL) ? 2 : 1, elimination(Seeding.MANUAL, false),
                ScoringPolicy.DEFAULT);
    }

    public static Tournament draft(int index, OrganizationId organization, GameTypeId game, Instant createdAt) {
        return Tournament.draft(new TournamentId(new UUID(20, index)), organization,
                new TournamentDetails("Cup " + index, null, venuesOf(organization), null, null, 2, null), setup(game), createdAt);
    }

    public static Tournament roundRobin(int index, OrganizationId organization, GameTypeId game, int legs) {
        return Tournament.draft(new TournamentId(new UUID(20, index)), organization,
                new TournamentDetails("Cup " + index, null, venuesOf(organization), null, null, 2, null),
                new TournamentSetup(game, game.equals(FOOSBALL) ? 2 : 1, new RoundRobinSpec(legs),
                        ScoringPolicy.DEFAULT), NOW);
    }

    public static Tournament draft(int index, OrganizationId organization, GameTypeId game) {
        return draft(index, organization, game, NOW);
    }

    public static Tournament open(int index, OrganizationId organization, GameTypeId game, Instant createdAt) {
        return draft(index, organization, game, createdAt).publish();
    }

    public static Tournament open(int index, OrganizationId organization, GameTypeId game) {
        return open(index, organization, game, NOW);
    }

    public static Registration solo(int index) {
        return new Registration(new RegistrationId(new UUID(21, index)), participant(index), "Player " + index,
                List.of(member(index)), null, NOW.plusSeconds(index));
    }

    public static Tournament withPlayers(Tournament tournament, int... players) {
        Tournament result = tournament;
        for (int index : players) {
            result = result.register(solo(index), NOW.plusSeconds(index));
        }
        return result;
    }

    public static Tournament started(Tournament tournament, long firstMatch) {
        AtomicLong next = new AtomicLong(firstMatch);
        return tournament.start(NOW, () -> new TournamentMatchId(new UUID(22, next.getAndIncrement())),
                new Random(1));
    }
}
