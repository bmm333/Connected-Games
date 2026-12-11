import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

export function VenuesView() {
  const { catalog } = useConsoleDependencies()
  const [selectedVenueId, setSelectedVenueId] = useState('')
  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues'],
    queryFn: () => catalog.listVenues(),
  })
  const activeVenueId = selectedVenueId || venuesQuery.data?.[0]?.id || ''
  const venueQuery = useQuery({
    queryKey: ['catalog', 'venue', activeVenueId],
    queryFn: () => catalog.getVenue(activeVenueId),
    enabled: Boolean(activeVenueId),
  })

  return (
    <AdminSectionShell
      title="Locali"
      description="Consulta i locali e i dettagli forniti dal Catalog."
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
          <Card elevated>
            <h2 className="mb-3 text-lg font-semibold">Elenco locali</h2>
            <ul className="space-y-2">
              {venuesQuery.data.map((venue) => (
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
          </Card>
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
        </div>
      )}
    </AdminSectionShell>
  )
}
