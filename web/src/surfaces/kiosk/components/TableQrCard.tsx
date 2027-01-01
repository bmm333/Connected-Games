import { useQuery } from '@tanstack/react-query'
import { QRCodeSVG } from 'qrcode.react'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { playerTableUrl } from '@shared/communication/config'

/**
 * The QR code that a player scans to open the table on the phone. ADR013: it holds the full address of the
 * player surface, never one relative to this page, which is served by the hub of the venue.
 */
export function TableQrCard({
  catalog,
  venueId,
  tableId,
  playerUrl,
}: {
  catalog: Pick<SimulatorCatalogRepository, 'listTables'>
  venueId?: string
  tableId: string
  playerUrl?: string
}) {
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'tables', venueId],
    queryFn: () => catalog.listTables(venueId!),
    enabled: Boolean(venueId),
  })
  const table = tablesQuery.data?.find((candidate) => candidate.id === tableId)
  if (!table) return null

  return (
    <section className="cg-card flex items-center gap-5">
      {playerUrl && (
        <div className="shrink-0 bg-white p-1.5">
          <QRCodeSVG
            value={playerTableUrl(playerUrl, table.code)}
            className="h-32 w-32"
            marginSize={1}
            title={`QR code del tavolo ${table.name}`}
          />
        </div>
      )}
      <div className="min-w-0 space-y-1">
        <h2 className="text-xl font-bold">Segui dal telefono</h2>
        <p className="text-sm text-[var(--cg-color-label-secondary)]">
          {playerUrl
            ? 'Inquadra il QR code o inserisci il codice del tavolo nell’app.'
            : 'Inserisci il codice del tavolo nell’app.'}
        </p>
        <p>
          <span className="sr-only">Codice tavolo </span>
          <strong className="text-2xl">{table.code}</strong>
        </p>
      </div>
    </section>
  )
}
