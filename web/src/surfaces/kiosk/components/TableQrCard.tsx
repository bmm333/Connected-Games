import { useQuery } from '@tanstack/react-query'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { TableLobbyClient } from '@domain/simulator'
import { TableQrCode } from '@surfaces/shared/TableQrCode'
import { TableSeats } from '@surfaces/shared/TableSeats'
import { useTableLobby } from '@surfaces/shared/useTableLobby'

/** How to open the table on the phone and, when the hub says its lobby (ADR026), to play the next match. */
export function TableQrCard({
  catalog,
  venueId,
  tableId,
  playerUrl,
  lobbies,
}: {
  catalog: Pick<SimulatorCatalogRepository, 'listTables'>
  venueId?: string
  tableId: string
  playerUrl?: string
  lobbies?: TableLobbyClient
}) {
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'tables', venueId],
    queryFn: () => catalog.listTables(venueId!),
    enabled: Boolean(venueId),
  })
  const state = useTableLobby(lobbies, tableId)
  const table = tablesQuery.data?.find((candidate) => candidate.id === tableId)
  if (!table) return null

  const lobby = state?.lobby
  const hubOffline = state?.hubOnline === false
  const showQr = playerUrl && !hubOffline

  return (
    <section className="cg-card space-y-4">
      <div className="flex items-center gap-5">
        {showQr && <TableQrCode table={table} playerUrl={playerUrl} joinCode={lobby?.joinCode} />}
        <div className="min-w-0 space-y-1">
          <h2 className="text-xl font-bold">{showQr && lobby ? 'Gioca dal telefono' : 'Segui dal telefono'}</h2>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            {showQr
              ? lobby
                ? 'Inquadra il QR code per prendere posto. Con il codice del tavolo puoi solo seguire la partita.'
                : 'Inquadra il QR code o inserisci il codice del tavolo nell’app.'
              : 'Inserisci il codice del tavolo nell’app.'}
          </p>
          <p>
            <span className="sr-only">Codice tavolo </span>
            <strong className="text-2xl">{table.code}</strong>
          </p>
        </div>
      </div>
      {playerUrl && hubOffline && (
        <p role="status" className="text-sm text-[var(--cg-color-status-warning)]">
          Il tavolo non è collegato: il QR code torna appena si ricollega.
        </p>
      )}
      {lobby && <TableSeats seats={lobby.seats} />}
    </section>
  )
}
