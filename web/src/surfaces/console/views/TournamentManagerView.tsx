import { useState } from 'react'
import { useQuery, type UseQueryResult } from '@tanstack/react-query'
import { Card } from '@ui'
import type {
  TournamentMatch,
  TournamentRegistration,
  TournamentStanding,
} from '@domain/tournament/TournamentRepository'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

type TournamentPanel = 'registrations' | 'matches' | 'standings'

export function TournamentManagerView() {
  const { tournaments } = useConsoleDependencies()
  const [selectedId, setSelectedId] = useState('')
  const [selectedMatchId, setSelectedMatchId] = useState('')
  const [activePanel, setActivePanel] = useState<TournamentPanel>('matches')

  const tournamentsQuery = useQuery({
    queryKey: ['tournaments'],
    queryFn: () => tournaments.listTournaments({ limit: 100 }),
  })

  const activeTournamentId = selectedId || tournamentsQuery.data?.[0]?.id || ''

  const tournamentQuery = useQuery({
    queryKey: ['tournament', activeTournamentId],
    queryFn: () => tournaments.getTournament(activeTournamentId),
    enabled: Boolean(activeTournamentId),
  })
  const registrationsQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'registrations'],
    queryFn: () => tournaments.listRegistrations(activeTournamentId, { limit: 100 }),
    enabled: Boolean(activeTournamentId) && activePanel === 'registrations',
  })
  const matchesQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'matches'],
    queryFn: () => tournaments.listMatches(activeTournamentId, { limit: 500 }),
    enabled: Boolean(activeTournamentId) && activePanel === 'matches',
  })
  const standingsQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'standings'],
    queryFn: () => tournaments.getStandings(activeTournamentId),
    enabled: Boolean(activeTournamentId) && activePanel === 'standings',
  })
  const tournamentMatchQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'match', selectedMatchId],
    queryFn: () => tournaments.getMatch(activeTournamentId, selectedMatchId),
    enabled: Boolean(activeTournamentId && selectedMatchId) && activePanel === 'matches',
  })

  return (
    <AdminSectionShell
      title="Gestione Tornei"
      description="Consulta tornei, iscrizioni, partite e classifiche."
    >
      {tournamentsQuery.isPending ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento tornei…</p></Card>
      ) : tournamentsQuery.isError ? (
        <Card elevated className="space-y-3">
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            {tournamentsQuery.error.message || 'Impossibile caricare i tornei.'}
          </p>
          <button type="button" className="cg-button cg-button-secondary" onClick={() => void tournamentsQuery.refetch()}>
            Riprova
          </button>
        </Card>
      ) : tournamentsQuery.data.length === 0 ? (
        <Card elevated>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            Nessun torneo visibile per questa sessione.
          </p>
        </Card>
      ) : (
        <div className="grid gap-6 lg:grid-cols-[minmax(16rem,0.8fr)_minmax(0,1.5fr)]">
          <Card elevated className="space-y-3">
            <h2 className="text-lg font-semibold">Tornei</h2>
            <ul className="space-y-2">
              {tournamentsQuery.data.map((tournament) => (
                <li key={tournament.id}>
                  <button
                    type="button"
                    aria-pressed={activeTournamentId === tournament.id}
                    onClick={() => {
                      setSelectedId(tournament.id)
                      setSelectedMatchId('')
                    }}
                    className={`w-full rounded-xl border p-3 text-left transition ${
                      activeTournamentId === tournament.id
                        ? 'border-[var(--cg-color-accent)] bg-[var(--cg-color-accent-tinted)]'
                        : 'border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-grouped)]'
                    }`}
                  >
                    <span className="block font-semibold">{tournament.name}</span>
                    <span className="mt-1 block text-xs text-[var(--cg-color-label-secondary)]">
                      {tournament.status} · {tournament.registeredCount} iscritti
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          </Card>

          <div className="space-y-4">
            {tournamentQuery.isPending ? (
              <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento dettaglio…</p></Card>
            ) : tournamentQuery.isError ? (
              <Card elevated className="space-y-3">
                <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                  {tournamentQuery.error.message || 'Impossibile caricare il torneo.'}
                </p>
                <button type="button" className="cg-button cg-button-secondary" onClick={() => void tournamentQuery.refetch()}>
                  Riprova
                </button>
              </Card>
            ) : !tournamentQuery.data ? (
              <Card elevated><p role="status">Il torneo selezionato non è più disponibile.</p></Card>
            ) : (
              <>
                <Card elevated className="space-y-3">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <p className="text-xs font-semibold uppercase tracking-wide text-[var(--cg-color-accent-label)]">
                        {tournamentQuery.data.status}
                      </p>
                      <h2 className="mt-1 text-xl font-bold">{tournamentQuery.data.name}</h2>
                      {tournamentQuery.data.description && (
                        <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                          {tournamentQuery.data.description}
                        </p>
                      )}
                    </div>
                    <span className="rounded-full bg-[var(--cg-color-bg-grouped)] px-3 py-1 text-xs">
                      {formatLabel(tournamentQuery.data.format.type)}
                    </span>
                  </div>
                  <p className="text-sm text-[var(--cg-color-label-secondary)]">
                    {tournamentQuery.data.registeredCount} / {tournamentQuery.data.maxParticipants ?? '∞'} partecipanti
                    {' · '}minimo {tournamentQuery.data.minParticipants}
                    {tournamentQuery.data.currentRound !== undefined &&
                      ` · turno ${tournamentQuery.data.currentRound}`}
                  </p>
                </Card>

                <Card elevated className="space-y-4">
                  <nav aria-label="Dati torneo" className="flex flex-wrap gap-2">
                    {([
                      ['matches', 'Partite'],
                      ['registrations', 'Iscrizioni'],
                      ['standings', 'Classifica'],
                    ] as const).map(([panel, label]) => (
                      <button
                        key={panel}
                        type="button"
                        aria-pressed={activePanel === panel}
                        onClick={() => setActivePanel(panel)}
                        className={activePanel === panel ? 'cg-button cg-button-primary' : 'cg-button cg-button-secondary'}
                      >
                        {label}
                      </button>
                    ))}
                  </nav>
                  <TournamentPanelContent
                    panel={activePanel}
                    registrationsQuery={registrationsQuery}
                    matchesQuery={matchesQuery}
                    standingsQuery={standingsQuery}
                    selectedMatchId={selectedMatchId}
                    onSelectMatch={setSelectedMatchId}
                    tournamentMatchQuery={tournamentMatchQuery}
                  />
                </Card>
              </>
            )}
          </div>
        </div>
      )}
      <p className="text-xs text-[var(--cg-color-label-secondary)]">
        Questa vista è in sola lettura: le operazioni di creazione e modifica non sono ancora esposte dal servizio Tournament.
      </p>
    </AdminSectionShell>
  )
}

function TournamentPanelContent({
  panel,
  registrationsQuery,
  matchesQuery,
  standingsQuery,
  selectedMatchId,
  onSelectMatch,
  tournamentMatchQuery,
}: {
  panel: TournamentPanel
  registrationsQuery: UseQueryResult<readonly TournamentRegistration[], Error>
  matchesQuery: UseQueryResult<readonly TournamentMatch[], Error>
  standingsQuery: UseQueryResult<readonly TournamentStanding[], Error>
  selectedMatchId: string
  onSelectMatch(matchId: string): void
  tournamentMatchQuery: UseQueryResult<TournamentMatch | undefined, Error>
}) {
  const query = panel === 'registrations'
    ? registrationsQuery
    : panel === 'matches' ? matchesQuery : standingsQuery

  if (query.isPending) {
    return <p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento dati…</p>
  }
  if (query.isError) {
    return (
      <div className="space-y-3">
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
          {query.error.message || 'Impossibile caricare i dati del torneo.'}
        </p>
        <button type="button" className="cg-button cg-button-secondary" onClick={() => void query.refetch()}>
          Riprova
        </button>
      </div>
    )
  }

  if (panel === 'registrations') {
    const registrations = registrationsQuery.data
    return registrations?.length ? (
      <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
        {registrations.map((registration) => (
          <li key={registration.id} className="flex flex-wrap justify-between gap-2 py-3 text-sm">
            <span className="font-medium">{registration.displayName}</span>
            <span className="text-[var(--cg-color-label-secondary)]">
              {registration.seed === undefined ? 'Seed non assegnato' : `Seed ${registration.seed}`}
            </span>
          </li>
        ))}
      </ul>
    ) : <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna iscrizione.</p>
  }

  if (panel === 'matches') {
    const matches = matchesQuery.data
    return matches?.length ? (
      <>
        <ul className="space-y-2">
          {matches.map((match) => (
            <li key={match.id} className="rounded-xl bg-[var(--cg-color-bg-grouped)] p-3 text-sm">
              <button
                type="button"
                aria-expanded={selectedMatchId === match.id}
                onClick={() => onSelectMatch(selectedMatchId === match.id ? '' : match.id)}
                className="w-full text-left"
              >
                <span className="flex flex-wrap justify-between gap-2">
                  <span className="font-medium">Turno {match.round} · {match.status}</span>
                  {match.result && <span>{match.result.redScore} – {match.result.blueScore}</span>}
                </span>
                <span className="mt-1 block text-[var(--cg-color-label-secondary)]">
                  {match.sides.find((side) => side.side === 'RED')?.displayName ?? 'Rosso'}
                  {' vs '}
                  {match.sides.find((side) => side.side === 'BLUE')?.displayName ?? 'Blu'}
                </span>
              </button>
            </li>
          ))}
        </ul>
        {selectedMatchId && (
          <div className="rounded-xl border border-[var(--cg-color-border-subtle)] p-3">
            {tournamentMatchQuery.isPending ? (
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento incontro…</p>
            ) : tournamentMatchQuery.isError ? (
              <div className="space-y-2">
                <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
                  {tournamentMatchQuery.error.message}
                </p>
                <button type="button" className="cg-button cg-button-secondary" onClick={() => void tournamentMatchQuery.refetch()}>
                  Riprova
                </button>
              </div>
            ) : !tournamentMatchQuery.data ? (
              <p className="text-sm text-[var(--cg-color-label-secondary)]">Incontro non più disponibile.</p>
            ) : (
              <>
                <p className="font-semibold">
                  Turno {tournamentMatchQuery.data.round} · {tournamentMatchQuery.data.status}
                </p>
                {tournamentMatchQuery.data.result && (
                  <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                    Risultato: {tournamentMatchQuery.data.result.redScore} – {tournamentMatchQuery.data.result.blueScore}
                    {' · '}fonte {tournamentMatchQuery.data.result.source}
                  </p>
                )}
              </>
            )}
          </div>
        )}
      </>
    ) : <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna partita generata.</p>
  }

  const standings = standingsQuery.data
  return standings?.length ? (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead className="text-xs text-[var(--cg-color-label-secondary)]">
          <tr><th className="p-2">Pos.</th><th className="p-2">Partecipante</th><th className="p-2">Pt.</th><th className="p-2">G</th><th className="p-2">V</th></tr>
        </thead>
        <tbody>
          {standings.map((standing) => (
            <tr key={standing.participantId} className="border-t border-[var(--cg-color-border-subtle)]">
              <td className="p-2">{standing.rank}</td>
              <td className="p-2 font-medium">{standing.displayName}</td>
              <td className="p-2">{standing.points}</td>
              <td className="p-2">{standing.played}</td>
              <td className="p-2">{standing.wins}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  ) : <p className="text-sm text-[var(--cg-color-label-secondary)]">Classifica non ancora disponibile.</p>
}

function formatLabel(value: string): string {
  return value.toLowerCase().replaceAll('_', ' ')
}
