import { useQuery } from '@tanstack/react-query'
import { Card } from '@ui'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type {
  TournamentRejectedResult,
  TournamentRejectionReason,
  TournamentRepository,
} from '@domain/tournament/TournamentRepository'
import { useTournamentPlaces } from './useTournamentPlaces'

const REJECTION_REASON_LABELS: Record<TournamentRejectionReason, string> = {
  NOT_ON_A_TABLE: 'Partita non assegnata a un tavolo',
  OTHER_TABLE: 'Giocata su un altro tavolo',
  OTHER_GAME: 'Altro gioco',
  OTHER_PARTICIPANTS: 'Giocatori diversi',
  ALREADY_PLAYED: 'Partita già giocata',
  OTHER_TENANT: 'Altra organizzazione',
}

function isForbidden(error: Error): boolean {
  return error.message.includes('(HTTP 403)')
}

export function TournamentRejectedResults({
  tournaments,
  catalog,
  tournamentId,
  organizationId,
  matchName,
}: {
  tournaments: TournamentRepository
  catalog: SimulatorCatalogRepository
  tournamentId: string
  organizationId: string
  matchName(tournamentMatchId: string): string | undefined
}) {
  const rejectedQuery = useQuery({
    queryKey: ['tournament', tournamentId, 'rejected-results'],
    queryFn: () => tournaments.listRejectedResults(tournamentId, { limit: 100 }),
    retry: (failureCount, error) => !isForbidden(error) && failureCount < 3,
  })
  const places = useTournamentPlaces(
    catalog,
    organizationId,
    rejectedQuery.data?.flatMap((result) => result.venueId ? [result.venueId] : []) ?? [],
  )

  if (rejectedQuery.isPending || (rejectedQuery.isError && isForbidden(rejectedQuery.error))) return null

  function placeOf(result: TournamentRejectedResult): string {
    if (result.venueId && result.tableId) return places.placeText(result.venueId, result.tableId)
    if (result.venueId) return places.venueName(result.venueId)
    return 'Tavolo sconosciuto'
  }

  return (
    <Card elevated role="region" aria-labelledby="tournament-rejected-results" className="space-y-3">
      <h3 id="tournament-rejected-results" className="text-lg font-semibold">Risultati scartati</h3>
      {rejectedQuery.isError ? (
        <div className="space-y-3">
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            {rejectedQuery.error.message || 'Impossibile caricare i risultati scartati.'}
          </p>
          <button type="button" className="cg-button cg-button-secondary" onClick={() => void rejectedQuery.refetch()}>
            Riprova
          </button>
        </div>
      ) : rejectedQuery.data.length === 0 ? (
        <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun risultato scartato.</p>
      ) : (
        <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
          {rejectedQuery.data.map((result) => {
            const name = matchName(result.tournamentMatchId)
            return (
              <li key={result.matchId} className="py-3 text-sm">
                <span className="flex flex-wrap justify-between gap-2">
                  <span className="font-semibold">{REJECTION_REASON_LABELS[result.reason]}</span>
                  <span className="font-semibold tabular-nums">{result.redScore} – {result.blueScore}</span>
                </span>
                {name && <span className="mt-1 block">{name}</span>}
                <span className="mt-1 block text-[var(--cg-color-label-secondary)]">
                  {placeOf(result)}
                  {' · '}
                  {new Date(result.endedAt).toLocaleString('it-IT', { dateStyle: 'short', timeStyle: 'short' })}
                </span>
              </li>
            )
          })}
        </ul>
      )}
    </Card>
  )
}
