import { useNetworkStatus } from '@shared/offline/useNetworkStatus'
import { useQuery } from '@tanstack/react-query'
import { Badge, Card } from '@ui'
import { Link } from 'react-router'
import { getPlayerDependencies } from '../composition-root'

const dependencies = getPlayerDependencies()

export function LobbyView() {
  const isOnline = useNetworkStatus()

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
  const occupiedTables = venueTables.flatMap(({ venue, tables }) =>
    tables
      .filter((table) => table.status === 'OCCUPIED')
      .map((table) => ({ venue, table })),
  )

  return (
    <div className="cg-mobile-page space-y-8">
      <header className="space-y-1">
        <div className="flex items-center justify-between gap-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-[0.14em] text-[var(--cg-color-accent-label)]">La tua arena</p>
            <h1 className="mt-1 text-3xl font-bold tracking-tight">
              {sessionQuery.data?.displayName
                ? `Ciao, ${sessionQuery.data.displayName}`
                : sessionQuery.data
                ? `Sessione ${sessionQuery.data.kind}`
                : 'Benvenuto'}
            </h1>
            <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">Tutto quello che ti serve per giocare.</p>
          </div>
          <Badge tone={isOnline ? 'success' : 'warning'}>{isOnline ? 'Online' : 'Offline'}</Badge>
        </div>
      </header>

      {occupiedTables.length > 0 && (
        <Card elevated className="space-y-5">
          <h2 className="text-sm font-semibold uppercase tracking-[0.12em] text-[var(--cg-color-accent-label)]">
            Partite in corso
          </h2>
          {occupiedTables.map(({ venue, table }) => (
            <div key={table.id} className="flex items-center justify-between gap-4">
              <div>
                <p className="font-semibold">{venue.name}</p>
                <p className="text-xs text-[var(--cg-color-label-secondary)]">{table.name}</p>
              </div>
              <Link to={`/match/${table.id}`} className="cg-button cg-button-primary">
                Apri partita
              </Link>
            </div>
          ))}
        </Card>
      )}

      <div className="flex items-end justify-between gap-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.12em] text-[var(--cg-color-accent-label)]">Scopri</p>
          <h2 className="mt-1 text-xl font-bold">Locali</h2>
        </div>
        <Link to="/scan-table" className="text-sm font-semibold text-[var(--cg-color-accent-label)]">Scansiona QR tavolo</Link>
      </div>

      {venuesQuery.isPending ? (
        <Card><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento locali…</p></Card>
      ) : venuesQuery.isError ? (
        <Card><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare i locali.</p></Card>
      ) : venuesQuery.data.length === 0 ? (
        <Card><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun locale disponibile.</p></Card>
      ) : tablesQuery.isPending ? (
        <Card><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento tavoli…</p></Card>
      ) : tablesQuery.isError ? (
        <Card><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare i tavoli dei locali.</p></Card>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {venueTables.map(({ venue, tables }) => (
            <Card elevated key={venue.id} className="space-y-3">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <p className="font-semibold">{venue.name}</p>
                  <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">{venue.city}</p>
                </div>
                <Badge tone="neutral">{venue.type}</Badge>
              </div>
              {tables.length === 0 ? (
                <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun tavolo disponibile.</p>
              ) : (
                <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
                  {tables.map((table) => (
                    <li key={table.id} className="flex items-center justify-between gap-3 py-3">
                      <div>
                        <p className="text-sm font-medium">{table.name}</p>
                        <Badge tone={table.status === 'OCCUPIED' ? 'blue' : 'neutral'}>{table.status}</Badge>
                      </div>
                      <Link
                        to={table.status === 'OCCUPIED' ? `/match/${table.id}` : `/table/${table.code}`}
                        className="cg-button cg-button-secondary text-sm"
                      >
                        {table.status === 'OCCUPIED' ? 'Partita' : 'Dettagli'}
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
          ))}
        </div>
      )}
    </div>
  )
}
