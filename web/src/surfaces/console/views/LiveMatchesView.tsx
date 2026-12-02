import { useQuery } from '@tanstack/react-query'
import type { Table, VenueSummary } from '@domain/catalog/TableLookup'
import type { Match } from '@domain/simulator'
import { Badge, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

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
    <AdminSectionShell title="Partite live" description="Controlla in tempo reale le partite attive nel locale.">
      <div className="grid gap-4 sm:grid-cols-3">
        <AdminMetric label="Partite in corso" value={liveQuery.isPending ? '…' : liveQuery.isError || catalogTablesQuery.isError ? '—' : String(activeMatches.length)} detail="Aggiornamento automatico" />
        <AdminMetric label="Stato feed" value={liveQuery.isError || catalogTablesQuery.isError ? 'Errore' : 'Attivo'} detail="Polling ogni 10s" />
        <AdminMetric label="Tavoli monitorati" value={catalogTablesQuery.isPending ? '…' : catalogTablesQuery.isError ? '—' : String(catalogTablesQuery.data?.tables.length ?? 0)} detail="Dal Catalog" />
      </div>

      {catalogTablesQuery.isError || liveQuery.isError ? (
        <Card elevated><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare le partite live.</p></Card>
      ) : catalogTablesQuery.isPending || liveQuery.isPending ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento partite in corso…</p></Card>
      ) : activeMatches.length === 0 ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna partita in corso al momento.</p></Card>
      ) : (
        <div className="grid gap-4 lg:grid-cols-2">
          {activeMatches.map(({ venue, table, match }) => {
            const red = match.sides.find((s) => s.side === 'RED')
            const blue = match.sides.find((s) => s.side === 'BLUE')
            return (
              <Card elevated key={match.id} className="space-y-5">
                <div className="flex items-center justify-between">
                  <span className="font-semibold">{venue.name} · {table.name}</span>
                  <Badge tone="success">LIVE</Badge>
                </div>
                <div className="flex items-center justify-between text-lg">
                  <span>{red?.displayName ?? 'Rosso'}</span>
                  <strong>{red?.score ?? 0}</strong>
                </div>
                <div className="flex items-center justify-between text-lg">
                  <span>{blue?.displayName ?? 'Blu'}</span>
                  <strong>{blue?.score ?? 0}</strong>
                </div>
                <p className="text-sm text-[var(--cg-color-label-secondary)]">
                  Avviata alle {new Date(match.startedAt).toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' })}
                </p>
              </Card>
            )
          })}
        </div>
      )}
    </AdminSectionShell>
  )
}
