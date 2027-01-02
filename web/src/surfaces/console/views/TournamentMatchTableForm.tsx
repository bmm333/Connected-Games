import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button } from '@ui'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { TournamentMatch, TournamentTable } from '@domain/tournament/TournamentRepository'

export function TournamentMatchTableForm({
  catalog,
  match,
  venues,
  gameTypeId,
  canPut,
  canChange,
  pending,
  onPutOnTable,
  onFreeTable,
}: {
  catalog: SimulatorCatalogRepository
  match: TournamentMatch
  venues: readonly { id: string; name: string }[]
  gameTypeId: string
  canPut: boolean
  canChange: boolean
  pending: boolean
  onPutOnTable(table: TournamentTable): void
  onFreeTable(): void
}) {
  const [venueId, setVenueId] = useState(
    match.table?.venueId ?? (venues.length === 1 ? venues[0].id : ''),
  )
  const [tableId, setTableId] = useState(match.table?.tableId ?? '')
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'venue', venueId, 'tables'],
    queryFn: () => catalog.listTables(venueId),
    enabled: canPut && canChange && Boolean(venueId),
  })
  const tables = tablesQuery.data?.filter((table) => table.gameTypeId === gameTypeId) ?? []
  const canFree = Boolean(match.table && !match.result)

  function tablePlaceholder(): string {
    if (!venueId) return 'Scegli prima il locale'
    if (tablesQuery.isPending) return 'Caricamento tavoli…'
    if (tablesQuery.isError) return 'Impossibile caricare i tavoli'
    return tables.length ? 'Seleziona un tavolo' : 'Nessun tavolo per questo gioco'
  }

  return (
    <form
      aria-label="Tavolo della partita"
      className="mt-4 grid gap-3 sm:grid-cols-2"
      onSubmit={(event) => {
        event.preventDefault()
        onPutOnTable({ venueId, tableId })
      }}
    >
      {canPut && canChange && (
        <>
          <label className="cg-field">
            <span className="cg-field-label">Locale</span>
            <select
              className="cg-input w-full"
              value={venueId}
              onChange={(event) => {
                setVenueId(event.target.value)
                setTableId('')
              }}
              required
            >
              <option value="">Seleziona un locale</option>
              {venues.map((venue) => (
                <option key={venue.id} value={venue.id}>{venue.name}</option>
              ))}
            </select>
          </label>
          <label className="cg-field">
            <span className="cg-field-label">Tavolo</span>
            <select
              className="cg-input w-full"
              value={tableId}
              onChange={(event) => setTableId(event.target.value)}
              required
              disabled={!venueId || tablesQuery.isPending}
            >
              <option value="">{tablePlaceholder()}</option>
              {tables.map((table) => (
                <option key={table.id} value={table.id}>{table.name}</option>
              ))}
            </select>
          </label>
        </>
      )}
      {!canChange && (
        <p role="status" className="text-sm text-[var(--cg-color-label-secondary)] sm:col-span-2">
          Il tavolo è in un locale che non gestisci.
        </p>
      )}
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        {canPut && (
          <Button
            type="submit"
            variant="secondary"
            disabled={
              pending ||
              !canChange ||
              !tableId ||
              (match.table?.venueId === venueId && match.table.tableId === tableId)
            }
          >
            {match.table ? 'Sposta sul tavolo' : 'Metti sul tavolo'}
          </Button>
        )}
        {canFree && (
          <Button type="button" variant="secondary" disabled={pending || !canChange} onClick={onFreeTable}>
            Libera tavolo
          </Button>
        )}
      </div>
    </form>
  )
}
