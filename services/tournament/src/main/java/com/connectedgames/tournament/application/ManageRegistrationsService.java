package com.connectedgames.tournament.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.connectedgames.tournament.application.port.in.Caller;
import com.connectedgames.tournament.application.port.in.Created;
import com.connectedgames.tournament.application.port.in.Idempotency;
import com.connectedgames.tournament.application.port.in.ManageRegistrationsUseCase;
import com.connectedgames.tournament.application.port.in.NewRegistration;
import com.connectedgames.tournament.application.port.out.IdempotencyRecords;
import com.connectedgames.tournament.application.port.out.TournamentRepository;
import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.registration.Member;
import com.connectedgames.tournament.domain.registration.Registration;
import com.connectedgames.tournament.domain.tournament.ParticipantKind;
import com.connectedgames.tournament.domain.tournament.Tournament;
import com.connectedgames.tournament.domain.tournament.UnknownRegistrationException;

public final class ManageRegistrationsService implements ManageRegistrationsUseCase {

    private final TournamentRepository tournaments;
    private final Clock clock;
    private final Supplier<UUID> ids;
    private final Replays replays;

    public ManageRegistrationsService(TournamentRepository tournaments, Clock clock, Supplier<UUID> ids,
                                      IdempotencyRecords records) {
        this.tournaments = tournaments;
        this.clock = clock;
        this.ids = ids;
        this.replays = new Replays(records, clock);
    }

    @Override
    public Registration register(Caller caller, TournamentId id, NewRegistration request) {
        Tournament tournament = Access.loadForUpdate(tournaments, caller, id);
        return add(caller, tournament, request, new RegistrationId(ids.get()));
    }

    @Override
    public Created<Registration> register(Caller caller, TournamentId id, NewRegistration request,
                                          Idempotency idempotency) {
        Tournament tournament = Access.loadForUpdate(tournaments, caller, id);
        RegistrationId registrationId = new RegistrationId(ids.get());
        Optional<UUID> earlier = replays.earlier(idempotency, registrationId.value());
        if (earlier.isPresent()) {
            RegistrationId first = new RegistrationId(earlier.get());
            return Created.replay(tournament.registration(first)
                    .orElseThrow(() -> new UnknownRegistrationException(first)));
        }
        return Created.fresh(add(caller, tournament, request, registrationId));
    }

    private Registration add(Caller caller, Tournament tournament, NewRegistration request,
                             RegistrationId registrationId) {
        List<Member> members = membersOf(caller, tournament, request);
        if (!caller.manages(tournament.organizationId()) && members.stream().noneMatch(m -> caller.is(m.playerId()))) {
            throw new ForbiddenException("A player can register only itself");
        }
        Instant now = clock.instant();
        ParticipantId participantId = participantOf(tournament, members);
        Registration registration = new Registration(registrationId, participantId, request.displayName(), members,
                null, now);
        tournaments.save(tournament.register(registration, now));
        return registration;
    }

    @Override
    public Registration seed(Caller caller, TournamentId id, RegistrationId registrationId, Integer seed) {
        Tournament tournament = Access.loadAsManager(tournaments, caller, id);
        Tournament updated = tournament.seed(registrationId, seed);
        if (!updated.equals(tournament)) {
            tournaments.save(updated);
        }
        return updated.registration(registrationId).orElseThrow();
    }

    @Override
    public void withdraw(Caller caller, TournamentId id, RegistrationId registrationId) {
        Tournament tournament = Access.loadForUpdate(tournaments, caller, id);
        Registration registration = tournament.registration(registrationId)
                .orElseThrow(() -> new UnknownRegistrationException(registrationId));
        boolean allowed = caller.manages(tournament.organizationId())
                || registration.members().stream().anyMatch(member -> caller.is(member.playerId()));
        if (!allowed) {
            throw new ForbiddenException("Only a player of the registration or a manager can withdraw it");
        }
        tournaments.save(tournament.withdraw(registrationId));
    }

    private List<Member> membersOf(Caller caller, Tournament tournament, NewRegistration request) {
        if (!request.members().isEmpty()) {
            return request.members();
        }
        if (tournament.setup().participantKind() != ParticipantKind.PLAYER) {
            throw new IllegalArgumentException("A squad needs its members");
        }
        if (caller.playerId() == null) {
            throw new IllegalArgumentException("The player to register is missing");
        }
        return List.of(new Member(caller.playerId(), request.displayName()));
    }

    private ParticipantId participantOf(Tournament tournament, List<Member> members) {
        if (tournament.setup().participantKind() == ParticipantKind.PLAYER) {
            return new ParticipantId(members.get(0).playerId().value().toString());
        }
        return new ParticipantId(ids.get().toString());
    }
}
