import { useQueries, useQuery } from '@tanstack/react-query'
import { ScanLine } from 'lucide-react'
import { Link, Navigate } from 'react-router'
import type { Table } from '@domain/catalog/TableLookup'
import { TABLE_STATUS_LABELS, TABLE_STATUS_TONES } from '@shared/lib/tableStatus'
import { Badge, Card, PageHeader } from '@ui'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

export function LobbyView() {
  const sessionQuery = useQuery({
    queryKey: ['auth', 'session'],
    queryFn: async () => (await dependencies.auth.getStoredSession()) ?? null,
  })

  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues'],
    queryFn: () => dependencies.catalog.listVenues(),
  })

  const venueIds = venuesQuery.data?.map((venue) => venue.id) ?? []
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'tables', venueIds],
    queryFn: async () => Promise.all(
      (venuesQuery.data ?? []).map(async (venue) => ({
        venue,
        tables: await dependencies.catalog.listTables(venue.id),
      })),
    ),
    enabled: venuesQuery.data !== undefined,
  })

  const venueTables = tablesQuery.data ?? []
  const tableIds = venueTables.flatMap(({ tables }) => tables.map((table) => table.id))
  // The status in the catalog does not follow the matches: only the match service knows what is being played.
  // One query for each table: one that does not answer must not hide or delay the others.
  const liveQueries = useQueries({
    queries: tableIds.map((id) => ({
      queryKey: ['match', 'live-table', id],
      queryFn: async () => (await dependencies.matches.getCurrentMatch(id))?.status === 'IN_PROGRESS',
      staleTime: 0,
      // The next round is the retry.
      retry: false,
      refetchInterval: 10_000,
    })),
  })
  // True, false, or undefined while it is not known.
  const liveByTable = new Map(tableIds.map((id, index) => [id, liveQueries[index]?.data]))
  const silentTables = liveQueries.filter((query) => query.data === undefined && query.errorUpdateCount > 0).length
  const isLive = (table: Table) => liveByTable.get(table.id) ?? false
  const shownStatus = (table: Table): Table['status'] | undefined => {
    if (table.status !== 'FREE' && table.status !== 'OCCUPIED') return table.status
    const live = liveByTable.get(table.id)
    return live === undefined ? undefined : live ? 'OCCUPIED' : 'FREE'
  }

  const liveTables = venueTables.flatMap(({ venue, tables }) =>
    tables
      .filter(isLive)
      .map((table) => ({ venue, table })),
  )
  const displayName = sessionQuery.data?.displayName

  // The venues need a session: without one the way in is the nickname form.
  if (sessionQuery.data === null && !sessionQuery.isFetching) return <Navigate to="/" replace />

  return (
    <div className="cg-mobile-page space-y-8">
      <PageHeader
        title={displayName ? `Ciao, ${displayName}` : 'Benvenuto'}
      />

      <Link to="/scan-table" className="cg-button cg-button-primary w-full">
        <ScanLine size={22} aria-hidden="true" />
        Scansiona QR tavolo
      </Link>

      {liveTables.length > 0 && (
        <section aria-labelledby="live-title" className="space-y-3">
          <h2 id="live-title" className="text-xl font-bold">Partite in corso</h2>
          <ul className="space-y-3">
            {liveTables.map(({ venue, table }) => (
              <li key={table.id}>
                <Card elevated className="flex items-center justify-between gap-4">
                  <div className="min-w-0">
                    <p className="font-semibold">{table.name}</p>
                    <p className="text-sm text-[var(--cg-color-label-secondary)]">{venue.name}</p>
                  </div>
                  <Link to={`/match/${table.id}`} state={{ tableName: table.name }} className="cg-button cg-button-primary shrink-0">
                    Apri partita
                  </Link>
                </Card>
              </li>
            ))}
          </ul>
        </section>
      )}

      {silentTables > 0 && (
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
          {silentTables === tableIds.length
            ? 'Impossibile sapere quali partite sono in corso.'
            : 'Di alcuni tavoli non si sa se c’è una partita in corso.'}
        </p>
      )}

      <section aria-labelledby="venues-title" className="space-y-3">
        <h2 id="venues-title" className="text-xl font-bold">Locali</h2>
        {venuesQuery.isPending ? (
          <Card elevated><p role="status" className="text-[var(--cg-color-label-secondary)]">Caricamento locali…</p></Card>
        ) : venuesQuery.isError ? (
          <Card elevated><p role="alert" className="text-[var(--cg-color-status-warning)]">Impossibile caricare i locali.</p></Card>
        ) : venuesQuery.data.length === 0 ? (
          <Card elevated><p className="text-[var(--cg-color-label-secondary)]">Nessun locale disponibile.</p></Card>
        ) : tablesQuery.isPending ? (
          <Card elevated><p role="status" className="text-[var(--cg-color-label-secondary)]">Caricamento tavoli…</p></Card>
        ) : tablesQuery.isError ? (
          <Card elevated><p role="alert" className="text-[var(--cg-color-status-warning)]">Impossibile caricare i tavoli dei locali.</p></Card>
        ) : (
          <div className="space-y-4">
            {venueTables.map(({ venue, tables }) => (
              <Card elevated key={venue.id}>
                <h3 className="text-lg font-semibold">{venue.name}</h3>
                <p className="text-sm text-[var(--cg-color-label-secondary)]">
                  {venue.city}{venue.type === 'PRIVATE' ? ' · Privato' : ''}
                </p>
                {tables.length === 0 ? (
                  <p className="mt-3 text-sm text-[var(--cg-color-label-secondary)]">Nessun tavolo disponibile.</p>
                ) : (
                  <ul className="mt-3 divide-y divide-[var(--cg-color-border-subtle)] border-t border-[var(--cg-color-border-subtle)]">
                    {tables.map((table) => (
                      <li key={table.id} className="flex items-center justify-between gap-3 py-3 last:pb-0">
                        <div className="flex min-w-0 flex-wrap items-center gap-2">
                          <p className="font-medium">{table.name}</p>
                          <StatusBadge status={shownStatus(table)} />
                        </div>
                        <Link
                          to={isLive(table) ? `/match/${table.id}` : `/table/${table.code}`}
                          state={{ tableName: table.name }}
                          className="cg-button cg-button-secondary shrink-0"
                        >
                          {isLive(table) ? 'Partita' : 'Dettagli'}
                        </Link>
                      </li>
                    ))}
                  </ul>
                )}
              </Card>
            ))}
          </div>
        )}
      </section>
    </div>
  )
}

function StatusBadge({ status }: { status: Table['status'] | undefined }) {
  if (status === undefined) return null
  return <Badge tone={TABLE_STATUS_TONES[status]}>{TABLE_STATUS_LABELS[status]}</Badge>
}
