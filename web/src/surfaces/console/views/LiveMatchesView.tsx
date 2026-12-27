import { useQuery } from '@tanstack/react-query'
import type { Table, VenueSummary } from '@domain/catalog/TableLookup'
import type { Match } from '@domain/simulator'
import { MatchEventFeed } from '@match/ui/MatchEventFeed'
import { MatchScoreboard } from '@match/ui/MatchScoreboard'
import { useGameRules } from '@surfaces/shared/useGameRules'
import { useMatchGoals } from '@surfaces/shared/useMatchGoals'
import { Badge, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminSectionShell } from './AdminSectionShell'

interface LiveTableMatch {
  readonly venue: VenueSummary
  readonly table: Table
  readonly match: Match
}

export function LiveMatchesView() {
  const { matches } = useConsoleDependencies()
  const catalogTablesQuery = useConsoleCatalogTables()

  const liveQuery = useQuery({
    queryKey: ['console', 'live-matches', catalogTablesQuery.data?.tables.map(({ table }) => table.id)],
    queryFn: async (): Promise<readonly LiveTableMatch[]> => {
      const matchResults = await Promise.all(
        (catalogTablesQuery.data?.tables ?? []).map(async ({ venue, table }) => {
          const match = await matches.getCurrentMatch(table.id)
          return match && match.status === 'IN_PROGRESS'
            ? { venue, table, match }
            : undefined
        }),
      )
      return matchResults.filter((item): item is LiveTableMatch => item !== undefined)
    },
    enabled: catalogTablesQuery.data !== undefined,
    refetchInterval: 10_000,
  })

  const activeMatches = liveQuery.data ?? []

  return (
    <AdminSectionShell title="Partite live" description="Si aggiornano ogni 10 secondi.">
      {catalogTablesQuery.isError || liveQuery.isError ? (
        <Card elevated><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare le partite live.</p></Card>
      ) : catalogTablesQuery.isPending || liveQuery.isPending ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento partite in corso…</p></Card>
      ) : activeMatches.length === 0 ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna partita in corso al momento.</p></Card>
      ) : (
        <div className="grid gap-4 xl:grid-cols-2">
          {activeMatches.map((item) => <LiveMatchCard key={item.match.id} {...item} />)}
        </div>
      )}
    </AdminSectionShell>
  )
}

function LiveMatchCard({ venue, table, match }: LiveTableMatch) {
  const { catalog, matches } = useConsoleDependencies()
  const feed = useMatchGoals(matches, match)
  const { point } = useGameRules(catalog)(match.gameTypeId)

  return (
    <Card elevated className="space-y-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">{table.name}</h2>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">{venue.name}</p>
        </div>
        <Badge tone="success">In corso</Badge>
      </div>
      <MatchScoreboard match={match} compact />
      {match.pointsToWin === 1 ? null : feed.isError ? (
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare i {point.many} della partita.</p>
      ) : (
        <div className="max-h-80 overflow-y-auto pr-2" tabIndex={0} role="region" aria-label={`Cronaca di ${table.name}`}>
          <MatchEventFeed match={match} goals={feed.goals} missing={feed.isPending ? 0 : feed.missing} point={point} />
        </div>
      )}
    </Card>
  )
}
