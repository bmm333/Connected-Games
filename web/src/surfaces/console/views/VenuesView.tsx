import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Badge, Button, Card, Input } from '@ui'
import type { Table } from '@domain/catalog/TableLookup'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

const TABLE_STATUS: Record<Table['status'], string> = {
  FREE: 'Libero',
  OCCUPIED: 'Occupato',
  OFFLINE: 'Offline',
  MAINTENANCE: 'Manutenzione',
}

export function VenuesView() {
  const { catalog } = useConsoleDependencies()
  const [selectedVenueId, setSelectedVenueId] = useState('')
  const [filter, setFilter] = useState('')
  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues'],
    queryFn: () => catalog.listVenues(),
  })
  const search = filter.trim().toLocaleLowerCase()
  const visibleVenues = (venuesQuery.data ?? []).filter((venue) =>
    search === '' ||
    venue.name.toLocaleLowerCase().includes(search) ||
    venue.city.toLocaleLowerCase().includes(search),
  )
  const activeVenueId = selectedVenueId || venuesQuery.data?.[0]?.id || ''
  const venueQuery = useQuery({
    queryKey: ['catalog', 'venue', activeVenueId],
    queryFn: () => catalog.getVenue(activeVenueId),
    enabled: Boolean(activeVenueId),
  })
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'venue', activeVenueId, 'tables'],
    queryFn: () => catalog.listTables(activeVenueId),
    enabled: Boolean(activeVenueId),
  })
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: () => catalog.listGameTypes(),
  })
  const gameTypeName = (gameTypeId: string) =>
    gameTypesQuery.data?.find((gameType) => gameType.id === gameTypeId)?.name ?? gameTypeId

  return (
    <AdminSectionShell
      title="Locali"
      description="Consulta i locali, i loro dettagli e i tavoli installati."
    >
      {venuesQuery.isPending ? (
        <Card elevated><p role="status">Caricamento locali…</p></Card>
      ) : venuesQuery.isError ? (
        <Card elevated className="space-y-3">
          <p role="alert">{venuesQuery.error.message || 'Impossibile caricare i locali.'}</p>
          <Button type="button" variant="secondary" onClick={() => void venuesQuery.refetch()}>
            Riprova
          </Button>
        </Card>
      ) : venuesQuery.data.length === 0 ? (
        <Card elevated><p role="status">Nessun locale disponibile.</p></Card>
      ) : (
        <div className="grid gap-6 lg:grid-cols-[minmax(16rem,0.8fr)_minmax(0,1.5fr)]">
          <Card elevated className="space-y-3">
            <h2 className="text-lg font-semibold">Elenco locali</h2>
            <Input
              aria-label="Cerca locale"
              placeholder="Cerca per nome o città…"
              value={filter}
              onChange={(event) => setFilter(event.target.value)}
            />
            {visibleVenues.length === 0 ? (
              <p role="status" className="text-sm">Nessun locale corrisponde alla ricerca.</p>
            ) : (
              <ul className="space-y-2">
                {visibleVenues.map((venue) => (
                  <li key={venue.id}>
                    <button
                      type="button"
                      aria-pressed={activeVenueId === venue.id}
                      onClick={() => setSelectedVenueId(venue.id)}
                      className={`w-full rounded-xl border p-3 text-left ${
                        activeVenueId === venue.id
                          ? 'border-[var(--cg-color-accent)] bg-[var(--cg-color-accent-tinted)]'
                          : 'border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-grouped)]'
                      }`}
                    >
                      <span className="block font-semibold">{venue.name}</span>
                      <span className="mt-1 block text-sm text-[var(--cg-color-label-secondary)]">
                        {venue.city} · {venue.type === 'PUBLIC' ? 'Pubblico' : 'Privato'}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </Card>
          <div className="space-y-4">
            {venueQuery.isPending ? (
              <Card elevated><p role="status">Caricamento dettagli locale…</p></Card>
            ) : venueQuery.isError ? (
              <Card elevated className="space-y-3">
                <p role="alert">{venueQuery.error.message || 'Impossibile caricare i dettagli del locale.'}</p>
                <Button type="button" variant="secondary" onClick={() => void venueQuery.refetch()}>
                  Riprova
                </Button>
              </Card>
            ) : (
              <Card elevated>
                <h2 className="text-lg font-semibold">{venueQuery.data.name}</h2>
                <dl className="mt-3 space-y-2 text-sm">
                  <div className="flex flex-wrap justify-between gap-2">
                    <dt className="text-[var(--cg-color-label-secondary)]">Città</dt>
                    <dd>{venueQuery.data.city}</dd>
                  </div>
                  <div className="flex flex-wrap justify-between gap-2">
                    <dt className="text-[var(--cg-color-label-secondary)]">Indirizzo</dt>
                    <dd>{venueQuery.data.address}</dd>
                  </div>
                  <div className="flex flex-wrap justify-between gap-2">
                    <dt className="text-[var(--cg-color-label-secondary)]">Tipo</dt>
                    <dd>{venueQuery.data.type === 'PUBLIC' ? 'Pubblico' : 'Privato'}</dd>
                  </div>
                </dl>
              </Card>
            )}
            <Card elevated className="space-y-3">
              <h2 className="text-lg font-semibold">Tavoli del locale</h2>
              {tablesQuery.isPending ? (
                <p role="status" className="text-sm">Caricamento tavoli…</p>
              ) : tablesQuery.isError ? (
                <div className="space-y-3">
                  <p role="alert" className="text-sm">
                    {tablesQuery.error.message || 'Impossibile caricare i tavoli del locale.'}
                  </p>
                  <Button type="button" variant="secondary" onClick={() => void tablesQuery.refetch()}>
                    Riprova
                  </Button>
                </div>
              ) : tablesQuery.data.length === 0 ? (
                <p role="status" className="text-sm">Nessun tavolo installato in questo locale.</p>
              ) : (
                <>
                  <p className="text-sm text-[var(--cg-color-label-secondary)]">
                    {tablesQuery.data.length} tavoli · {tablesQuery.data.filter((table) => table.status === 'FREE').length} liberi
                  </p>
                  <ul className="divide-y divide-[var(--cg-color-border-subtle)]">
                    {tablesQuery.data.map((table) => (
                      <li key={table.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
                        <span>
                          <span className="block font-medium">{table.name}</span>
                          <span className="block text-[var(--cg-color-label-secondary)]">
                            {gameTypeName(table.gameTypeId)} · <span className="font-mono">{table.code}</span>
                          </span>
                        </span>
                        <Badge>{TABLE_STATUS[table.status]}</Badge>
                      </li>
                    ))}
                  </ul>
                </>
              )}
            </Card>
          </div>
        </div>
      )}
    </AdminSectionShell>
  )
}
