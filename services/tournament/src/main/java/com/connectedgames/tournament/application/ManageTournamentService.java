package com.connectedgames.tournament.application;

import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.Created;
import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.in.ManageTournamentUseCase;
import com.connectedgames.tournament.application.port.in.NewTournament;
import com.connectedgames.tournament.application.port.in.TournamentChanges;
import com.connectedgames.tournament.application.port.out.GameTypeCatalog;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.application.port.out.VenueCatalog;
import com.connectedgames.tournament.domain.GameTypeId;
import com.connectedgames.tournament.domain.OrganizationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.TournamentMatchId;
import com.connectedgames.tournament.domain.VenueId;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.TournamentDetails;
import com.connectedgames.tournament.domain.tournament.TournamentSetup;

public final class ManageTournamentService implements ManageTournamentUseCase {

    private final TournamentRepository tournaments;
    private final GameTypeCatalog gameTypes;
    private final VenueCatalog venues;
    private final Clock clock;
    private final Supplier<UUID> ids;
    private final RandomGenerator random;
    private final Replays replays;

    public ManageTournamentService(TournamentRepository tournaments, GameTypeCatalog gameTypes, VenueCatalog venues,
                                   Clock clock, Supplier<UUID> ids, RandomGenerator random,
                                   IdempotencyRecords records) {
        this.tournaments = tournaments;
        this.gameTypes = gameTypes;
        this.venues = venues;
        this.clock = clock;
        this.ids = ids;
        this.random = random;
        this.replays = new Replays(records, clock);
    }

    @Override
    public Tournament create(Caller caller, NewTournament request) {
        requireOrganizer(caller, request.organizationId(), request.venueIds());
        return draft(request, new TournamentId(ids.get()));
    }

    @Override
    public Created<Tournament> create(Caller caller, NewTournament request, Idempotency idempotency) {
        requireOrganizer(caller, request.organizationId(), request.venueIds());
        TournamentId id = new TournamentId(ids.get());
        Optional<UUID> earlier = replays.earlier(idempotency, id.value());
        if (earlier.isPresent()) {
            return Created.replay(Access.load(tournaments, caller, new TournamentId(earlier.get())));
        }
        return Created.fresh(draft(request, id));
    }

    private void requireOrganizer(Caller caller, OrganizationId organizationId, Set<VenueId> venueIds) {
        if (venueIds.isEmpty()) {
            throw new IllegalArgumentException("A tournament has at least one venue");
        }
        if (!caller.managesAll(organizationId, venueIds)) {
            throw new ForbiddenException("Only a manager of every venue of the tournament can choose them");
        }
        if (venueIds.size() > TournamentDetails.MAX_VENUES) {
            throw new IllegalArgumentException("A tournament has at most " + TournamentDetails.MAX_VENUES
                    + " venues");
        }
    }

    private void requireVenuesOf(OrganizationId organizationId, Set<VenueId> venueIds) {
        for (VenueId venueId : venueIds) {
            OrganizationId owner = venues.organizationOf(venueId)
                    .orElseThrow(() -> new IllegalArgumentException("The venue " + venueId.value()
                            + " does not exist"));
            if (!owner.equals(organizationId)) {
                throw new IllegalArgumentException("The venue " + venueId.value() + " is not of the organization");
            }
        }
    }

    private Tournament draft(NewTournament request, TournamentId id) {
        TournamentDetails details = new TournamentDetails(request.name(), request.description(), request.venueIds(),
                request.startsAt(), request.registrationClosesAt(), request.minParticipants(),
                request.maxParticipants());
        requireVenuesOf(request.organizationId(), details.venueIds());
        int squadSize = squadSizeOf(request.gameTypeId());
        TournamentSetup setup = new TournamentSetup(request.gameTypeId(), squadSize, request.format(),
                request.scoring());
        Tournament tournament = Tournament.draft(id, request.organizationId(), details, setup, clock.instant());
        tournaments.save(tournament);
        return tournament;
    }

    @Override
    public Tournament update(Caller caller, TournamentId id, TournamentChanges changes) {
        Tournament current = Access.loadAsOrganizer(tournaments, caller, id);
        changes.venueIds().ifPresent(venueIds -> requireOrganizer(caller, current.organizationId(), venueIds));
        TournamentSetup setup = changedSetup(current.setup(), changes);
        TournamentDetails details = changedDetails(current.details(), changes);
        changes.venueIds().ifPresent(venueIds -> requireVenuesOf(current.organizationId(), venueIds));
        Tournament updated = current;
        if (!setup.equals(current.setup())) {
            updated = updated.reconfigure(setup);
        }
        if (!details.equals(current.details())) {
            updated = updated.edit(details);
        }
        return saveIfChanged(current, updated);
    }

    @Override
    public void delete(Caller caller, TournamentId id) {
        Tournament tournament = Access.loadAsOrganizer(tournaments, caller, id);
        tournament.ensureDeletable();
        tournaments.delete(id);
    }

    @Override
    public Tournament publish(Caller caller, TournamentId id) {
        return transition(caller, id, Tournament::publish);
    }

    @Override
    public Tournament start(Caller caller, TournamentId id) {
        return transition(caller, id,
                tournament -> tournament.start(clock.instant(), () -> new TournamentMatchId(ids.get()), random));
    }

    @Override
    public Tournament cancel(Caller caller, TournamentId id) {
        return transition(caller, id, Tournament::cancel);
    }

    private Tournament transition(Caller caller, TournamentId id, UnaryOperator<Tournament> action) {
        Tournament current = Access.loadAsOrganizer(tournaments, caller, id);
        return saveIfChanged(current, action.apply(current));
    }

    private Tournament saveIfChanged(Tournament current, Tournament updated) {
        if (!updated.equals(current)) {
            tournaments.save(updated);
        }
        return updated;
    }

    private int squadSizeOf(GameTypeId gameTypeId) {
        return gameTypes.participantsPerSide(gameTypeId)
                .orElseThrow(() -> new IllegalArgumentException("The game type does not exist"));
    }

    private TournamentSetup changedSetup(TournamentSetup setup, TournamentChanges changes) {
        GameTypeId gameTypeId = changes.gameTypeId().orElse(setup.gameTypeId());
        int squadSize = gameTypeId.equals(setup.gameTypeId()) ? setup.squadSize() : squadSizeOf(gameTypeId);
        return new TournamentSetup(gameTypeId, squadSize, changes.format().orElse(setup.format()),
                changes.scoring().orElse(setup.scoring()));
    }

    private TournamentDetails changedDetails(TournamentDetails details, TournamentChanges changes) {
        return new TournamentDetails(changes.name().orElse(details.name()),
                changes.description().applyTo(details.description()), changes.venueIds().orElse(details.venueIds()),
                changes.startsAt().applyTo(details.startsAt()),
                changes.registrationClosesAt().applyTo(details.registrationClosesAt()),
                changes.minParticipants().orElse(details.minParticipants()),
                changes.maxParticipants().applyTo(details.maxParticipants()));
    }
}
