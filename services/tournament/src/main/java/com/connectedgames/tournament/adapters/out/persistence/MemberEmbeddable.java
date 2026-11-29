package com.connectedgames.tournament.adapters.out.persistence;

import java.util.UUID;

import com.connectedgames.tournament.domain.PlayerId;
import com.connectedgames.tournament.domain.registration.Member;

import jakarta.persistence.Embeddable;

@Embeddable
record MemberEmbeddable(UUID tournamentId, UUID playerId, String displayName) {

    static MemberEmbeddable from(UUID tournamentId, Member member) {
        return new MemberEmbeddable(tournamentId, member.playerId().value(), member.displayName());
    }

    Member toDomain() {
        return new Member(new PlayerId(playerId), displayName);
    }
}
