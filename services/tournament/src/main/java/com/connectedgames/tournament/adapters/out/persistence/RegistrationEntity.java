package com.connectedgames.tournament.adapters.out.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.annotations.BatchSize;

import com.connectedgames.tournament.domain.ParticipantId;
import com.connectedgames.tournament.domain.RegistrationId;
import com.connectedgames.tournament.domain.registration.Registration;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "registration")
class RegistrationEntity {

    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tournament_id")
    private TournamentEntity tournament;
    private int position;
    private String participantId;
    private String displayName;
    private Integer seed;
    private Instant registeredAt;

    @ElementCollection
    @CollectionTable(name = "registration_member", joinColumns = @JoinColumn(name = "registration_id"))
    @OrderColumn(name = "position")
    @BatchSize(size = 64)
    private List<MemberEmbeddable> members = new ArrayList<>();

    protected RegistrationEntity() {
    }

    static RegistrationEntity create(TournamentEntity tournament, UUID id) {
        RegistrationEntity row = new RegistrationEntity();
        row.tournament = tournament;
        row.id = id;
        return row;
    }

    UUID id() {
        return id;
    }

    void update(int position, Registration registration) {
        this.position = position;
        participantId = registration.participantId().value();
        displayName = registration.displayName();
        seed = registration.seed();
        registeredAt = registration.registeredAt();
        List<MemberEmbeddable> updated = registration.members().stream()
                .map(member -> MemberEmbeddable.from(tournament.id(), member))
                .toList();
        if (!members.equals(updated)) {
            members.clear();
            members.addAll(updated);
        }
    }

    Registration toDomain() {
        return new Registration(new RegistrationId(id), new ParticipantId(participantId), displayName,
                members.stream().map(MemberEmbeddable::toDomain).toList(), seed, registeredAt);
    }
}
