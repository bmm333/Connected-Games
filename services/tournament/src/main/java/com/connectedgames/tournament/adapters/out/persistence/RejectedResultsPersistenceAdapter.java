package com.connectedgames.tournament.adapters.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.connectedgames.tournament.application.port.in.Page;
import com.connectedgames.tournament.application.port.out.RejectedResults;
import com.connectedgames.tournament.domain.MatchId;
import com.connectedgames.tournament.domain.TournamentId;
import com.connectedgames.tournament.domain.match.RejectedResult;
import com.connectedgames.tournament.domain.match.RejectionReason;

import jakarta.persistence.EntityManager;

@Component
@Transactional
class RejectedResultsPersistenceAdapter implements RejectedResults {

    private final EntityManager entityManager;

    RejectedResultsPersistenceAdapter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void add(TournamentId tournament, RejectedResult result) {
        entityManager.createNativeQuery("""
                INSERT INTO {h-schema}rejected_result (match_id, tournament_id, tournament_match_id, reason,
                    venue_id, table_id, game_type_id, winner_side, red_participant_id, blue_participant_id,
                    red_score, blue_score, ended_at, received_at)
                VALUES (:matchId, :tournamentId, :tournamentMatchId, :reason, :venueId, :tableId, :gameTypeId,
                    :winnerSide, :red, :blue, :redScore, :blueScore, :endedAt, :receivedAt)
                ON CONFLICT (match_id) DO NOTHING
                """)
                .setParameter("matchId", result.matchId().value())
                .setParameter("tournamentId", tournament.value())
                .setParameter("tournamentMatchId", result.tournamentMatchId().value())
                .setParameter("reason", result.reason().name())
                .setParameter("venueId", result.venueId() == null ? null : result.venueId().value())
                .setParameter("tableId", result.tableId() == null ? null : result.tableId().value())
                .setParameter("gameTypeId", result.gameTypeId() == null ? null : result.gameTypeId().value())
                .setParameter("winnerSide", result.winnerSide() == null ? null : result.winnerSide().name())
                .setParameter("red", result.red() == null ? null : result.red().value())
                .setParameter("blue", result.blue() == null ? null : result.blue().value())
                .setParameter("redScore", result.redScore())
                .setParameter("blueScore", result.blueScore())
                .setParameter("endedAt", result.endedAt())
                .setParameter("receivedAt", result.receivedAt())
                .executeUpdate();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RejectionReason> reasonOf(MatchId match) {
        return Optional.ofNullable(entityManager.find(RejectedResultEntity.class, match.value()))
                .map(RejectedResultEntity::reason);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RejectedResult> of(TournamentId tournament, Page page) {
        return entityManager.createQuery("select r from RejectedResultEntity r where r.tournamentId = :tournament "
                        + "order by r.receivedAt desc, r.matchId", RejectedResultEntity.class)
                .setParameter("tournament", tournament.value())
                .setFirstResult(page.offset())
                .setMaxResults(page.limit())
                .getResultList().stream()
                .map(RejectedResultEntity::toDomain)
                .toList();
    }
}
