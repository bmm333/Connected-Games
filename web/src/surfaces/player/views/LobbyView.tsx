import { useQuery } from '@tanstack/react-query'
import { ScanLine } from 'lucide-react'
import { Link } from 'react-router'
import type { Table } from '@domain/catalog/TableLookup'
import { useGameRules } from '@surfaces/shared/useGameRules'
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

  const rulesOf = useGameRules(dependencies.catalog)
  // A game with only a winner has no score to follow live.
  const isLive = (table: Table) => table.status === 'OCCUPIED' && !rulesOf(table.gameTypeId).resultOnly

  const venueTables = tablesQuery.data ?? []
  const occupiedTables = venueTables.flatMap(({ venue, tables }) =>
    tables
      .filter(isLive)
      .map((table) => ({ venue, table })),
  )
  const displayName = sessionQuery.data?.displayName

  return (
    <div className="cg-mobile-page space-y-8">
      <PageHeader
        title={displayName ? `Ciao, ${displayName}` : 'Benvenuto'}
      />

      <Link to="/scan-table" className="cg-button cg-button-primary w-full">
        <ScanLine size={22} aria-hidden="true" />
        Scansiona QR tavolo
      </Link>

      {occupiedTables.length > 0 && (
        <section aria-labelledby="live-title" className="space-y-3">
          <h2 id="live-title" className="text-xl font-bold">Partite in corso</h2>
          <ul className="space-y-3">
            {occupiedTables.map(({ venue, table }) => (
              <li key={table.id}>
                <Card elevated className="flex items-center justify-between gap-4">
                  <div className="min-w-0">
                    <p className="font-semibold">{table.name}</p>
                    <p className="text-sm text-[var(--cg-color-label-secondary)]">{venue.name}</p>
                  </div>
                  <Link to={`/match/${table.id}`} className="cg-button cg-button-primary shrink-0">
                    Apri partita
                  </Link>
                </Card>
              </li>
            ))}
          </ul>
        </section>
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
                          <Badge tone={TABLE_STATUS_TONES[table.status]}>{TABLE_STATUS_LABELS[table.status]}</Badge>
                        </div>
                        <Link
                          to={isLive(table) ? `/match/${table.id}` : `/table/${table.code}`}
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
