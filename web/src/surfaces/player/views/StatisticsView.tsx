import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { resultText } from '@domain/catalog/gameRules'
import { MatchEventFeed } from '@match/ui/MatchEventFeed'
import { MatchScoreboard } from '@match/ui/MatchScoreboard'
import { useGameRules } from '@surfaces/shared/useGameRules'
import { Card, PageHeader } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

const RESULT_LABELS: Record<string, string> = { WIN: 'Vittoria', LOSS: 'Sconfitta', DRAW: 'Pareggio' }

export function StatisticsView() {
  const [selectedMatchId, setSelectedMatchId] = useState('')
  const sessionQuery = useQuery({
    queryKey: ['auth', 'session'],
    queryFn: async () => (await dependencies.auth.getStoredSession()) ?? null,
  })

  const participantId = sessionQuery.data?.playerId
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: () => dependencies.catalog.listGameTypes(),
    enabled: Boolean(participantId),
  })

  const summaryQuery = useQuery({
    queryKey: ['stats', 'participant', participantId],
    queryFn: async () =>
      (await dependencies.stats.getParticipantSummary(participantId!)) ?? null,
    enabled: Boolean(participantId),
  })

  const summary = summaryQuery.data
  const gameTypeNames = new Map((gameTypesQuery.data ?? []).map((gameType) => [
    gameType.id,
    gameType.name,
  ]))
  const matchesQuery = useQuery({
    queryKey: ['stats', 'participant', participantId, 'matches'],
    queryFn: () => dependencies.stats.getParticipantMatches(participantId!, { limit: 20 }),
    enabled: Boolean(participantId),
  })
  const matchResultQuery = useQuery({
    queryKey: ['stats', 'match', selectedMatchId],
    queryFn: async () => (await dependencies.stats.getMatchResult(selectedMatchId)) ?? null,
    enabled: Boolean(selectedMatchId),
  })
  const rulesOf = useGameRules(dependencies.catalog)
  const selectedRules = rulesOf(matchResultQuery.data?.gameTypeId)
  const winRate = summary && summary.matches > 0
    ? Math.round((summary.wins / summary.matches) * 100)
    : 0

  return (
    <div className="cg-mobile-page space-y-8">
      <PageHeader title="Le tue statistiche" />

      {sessionQuery.isError ? (
        <Card elevated>
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            Impossibile caricare la sessione del giocatore.
          </p>
        </Card>
      ) : !participantId && !sessionQuery.isPending ? (
        <Card elevated>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            Crea una sessione guest o accedi al tuo profilo per visualizzare le statistiche.
          </p>
          <Link to="/" className="cg-button cg-button-primary mt-4">
            Continua come guest
          </Link>
        </Card>
      ) : summaryQuery.isPending ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento statistiche…</p></Card>
      ) : summaryQuery.isError ? (
        <Card elevated><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare le statistiche.</p></Card>
      ) : !summary ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna partita completata finora.</p></Card>
      ) : (
        <>
          <div className="cg-metrics">
            <div className="cg-metric">
              <p className="cg-metric-label">Partite giocate</p>
              <p className="cg-metric-value">{summary.matches}</p>
              <p className="cg-metric-detail">{summary.draws} pareggi</p>
            </div>
            <div className="cg-metric">
              <p className="cg-metric-label">Vittorie</p>
              <p className="cg-metric-value">{summary.wins}</p>
              <p className="cg-metric-detail">{winRate}% delle partite, {summary.losses} perse</p>
            </div>
            <div className="cg-metric">
              <p className="cg-metric-label">Punti fatti / subiti</p>
              <p className="cg-metric-value">{summary.pointsFor} / {summary.pointsAgainst}</p>
            </div>
          </div>

          {summary.byGameType.length > 0 && (
            <Card>
              <h2 className="font-semibold">Per gioco</h2>
              <div className="mt-4 space-y-3">
                {summary.byGameType.map((gt) => (
                  <div key={gt.gameTypeId} className="flex items-center justify-between text-sm border-b border-[var(--cg-color-border-subtle)] pb-2 last:border-0">
                    <span>{gameTypeNames.get(gt.gameTypeId) ?? gt.gameTypeId}</span>
                    <span>{gt.matches} partite, {gt.wins} vinte</span>
                  </div>
                ))}
              </div>
              {gameTypesQuery.isError && (
                <p role="alert" className="mt-3 text-xs text-[var(--cg-color-status-warning)]">
                  Impossibile caricare i nomi delle tipologie.
                </p>
              )}
            </Card>
          )}
        </>
      )}

      {participantId && (
        <section className="space-y-4">
          <h2 className="text-xl font-bold">Partite recenti</h2>
          {matchesQuery.isPending ? (
            <Card><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento partite…</p></Card>
          ) : matchesQuery.isError ? (
            <Card className="space-y-3">
              <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                Impossibile caricare lo storico delle partite.
              </p>
              <button type="button" className="cg-button cg-button-secondary" onClick={() => void matchesQuery.refetch()}>
                Riprova
              </button>
            </Card>
          ) : matchesQuery.data.length === 0 ? (
            <Card><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna partita nello storico.</p></Card>
          ) : (
            <Card>
              <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
                {matchesQuery.data.map((match) => (
                  <li key={match.matchId} className="py-3 first:pt-0 last:pb-0">
                    <button
                      type="button"
                      aria-expanded={selectedMatchId === match.matchId}
                      onClick={() => setSelectedMatchId((current) =>
                        current === match.matchId ? '' : match.matchId)}
                      className="flex w-full flex-wrap items-center justify-between gap-2 text-left"
                    >
                      <span>
                        <span className="block font-semibold">
                          {match.opponentDisplayName ?? 'Avversario'}
                        </span>
                        <span className="text-xs text-[var(--cg-color-label-secondary)]">
                          {new Date(match.endedAt).toLocaleDateString('it-IT')} · {RESULT_LABELS[match.result] ?? match.result}
                        </span>
                      </span>
                      <span className="text-lg font-bold tabular-nums">
                        {resultText(match.pointsFor, match.pointsAgainst, rulesOf(match.gameTypeId), ' – ')}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            </Card>
          )}

          {selectedMatchId && (
            <Card className="space-y-3">
              <h3 className="font-semibold">Dettaglio partita</h3>
              {matchResultQuery.isPending ? (
                <p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento dettaglio…</p>
              ) : matchResultQuery.isError ? (
                <div className="space-y-2">
                  <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                    Impossibile caricare il dettaglio della partita.
                  </p>
                  <button type="button" className="cg-button cg-button-secondary" onClick={() => void matchResultQuery.refetch()}>
                    Riprova
                  </button>
                </div>
              ) : !matchResultQuery.data ? (
                <p className="text-sm text-[var(--cg-color-label-secondary)]">Dettaglio non disponibile.</p>
              ) : (
                <>
                  <MatchScoreboard match={matchResultQuery.data} compact />
                  {matchResultQuery.data.tournamentMatchId && (
                    <p className="text-xs text-[var(--cg-color-label-secondary)]">
                      Partita di torneo
                    </p>
                  )}
                  {matchResultQuery.data.points.length > 0 && matchResultQuery.data.pointsToWin > 1 && (
                    <MatchEventFeed
                      point={selectedRules.point}
                      match={{ ...matchResultQuery.data, status: 'COMPLETED' }}
                      goals={matchResultQuery.data.points.map((point) => ({
                        side: point.side,
                        occurredAt: point.occurredAt,
                        red: point.redScore,
                        blue: point.blueScore,
                      }))}
                    />
                  )}
                </>
              )}
            </Card>
          )}
        </section>
      )}
    </div>
  )
}
