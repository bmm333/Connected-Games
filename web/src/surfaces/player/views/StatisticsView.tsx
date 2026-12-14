import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { Card, ThemeToggle } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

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
  const winRate = summary && summary.matches > 0
    ? Math.round((summary.wins / summary.matches) * 100)
    : 0

  return (
    <div className="cg-mobile-page space-y-8">
      <header className="flex items-start justify-between gap-4">
        <div>
          <Link to="/lobby" className="text-sm font-semibold text-[var(--cg-color-accent-label)]">← Lobby</Link>
          <p className="mt-4 text-xs font-semibold uppercase tracking-[0.14em] text-[var(--cg-color-accent-label)]">Il tuo rendimento</p>
          <h1 className="mt-1 text-3xl font-bold">Le tue statistiche</h1>
          <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">Segui i tuoi progressi e i risultati ufficiali.</p>
        </div>
        <ThemeToggle />
      </header>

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
          <Link to="/" className="mt-3 inline-block text-sm font-semibold text-[var(--cg-color-accent-label)]">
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
          <div className="grid gap-4 sm:grid-cols-3">
            <Card elevated>
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Partite giocate</p>
              <p className="mt-2 text-4xl font-bold">{summary.matches}</p>
              <p className="mt-2 text-sm text-[var(--cg-color-label-secondary)]">{summary.draws} pareggi</p>
            </Card>
            <Card>
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Vittorie</p>
              <p className="mt-2 text-3xl font-bold">{summary.wins}</p>
              <p className="mt-2 text-sm text-[var(--cg-color-label-secondary)]">{winRate}% delle partite</p>
            </Card>
            <Card>
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Punti fatti / subiti</p>
              <p className="mt-2 text-3xl font-bold">{summary.pointsFor} <span className="text-base font-medium">/ {summary.pointsAgainst}</span></p>
              <p className="mt-2 text-sm text-[var(--cg-color-label-secondary)]">Sconfitte: {summary.losses}</p>
            </Card>
          </div>

          {summary.byGameType.length > 0 && (
            <Card>
              <h2 className="font-semibold">Per tipologia di gioco</h2>
              <div className="mt-4 space-y-3">
                {summary.byGameType.map((gt) => (
                  <div key={gt.gameTypeId} className="flex items-center justify-between text-sm border-b border-[var(--cg-color-border-subtle)] pb-2 last:border-0">
                    <span>{gameTypeNames.get(gt.gameTypeId) ?? gt.gameTypeId}</span>
                    <span>{gt.wins}V / {gt.losses}P ({gt.matches} totali)</span>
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
                          {new Date(match.endedAt).toLocaleDateString('it-IT')} · {match.result}
                        </span>
                      </span>
                      <span className="font-mono text-lg">
                        {match.pointsFor} – {match.pointsAgainst}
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
                  <div className="flex justify-around text-center">
                    {matchResultQuery.data.sides.map((side) => (
                      <div key={side.side}>
                        <p className="text-sm text-[var(--cg-color-label-secondary)]">
                          {side.displayName ?? side.side}
                        </p>
                        <p className="text-3xl font-bold">{side.score}</p>
                      </div>
                    ))}
                  </div>
                  {matchResultQuery.data.tournamentMatchId && (
                    <p className="text-xs text-[var(--cg-color-label-secondary)]">
                      Incontro torneo: {matchResultQuery.data.tournamentMatchId}
                    </p>
                  )}
                  {matchResultQuery.data.points.length > 0 && (
                    <ol className="space-y-1 border-t border-[var(--cg-color-border-subtle)] pt-3 text-xs">
                      {matchResultQuery.data.points.map((point) => (
                        <li key={point.seq}>
                          Punto {point.seq}: {point.side} · {point.redScore}–{point.blueScore}
                        </li>
                      ))}
                    </ol>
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
