import { useQuery } from '@tanstack/react-query'
import { QRCodeSVG } from 'qrcode.react'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { playerTableUrl } from '@shared/communication/config'
import { Card } from '@ui'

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
    <Card elevated className="mx-auto mt-8 flex max-w-4xl flex-col items-center gap-6 p-6 sm:flex-row sm:p-8">
      {playerUrl && (
        <div className="rounded-xl bg-white p-3">
          <QRCodeSVG
            value={playerTableUrl(playerUrl, table.code)}
            size={168}
            marginSize={1}
            title={`QR code del tavolo ${table.name}`}
          />
        </div>
      )}
      <div className="space-y-2 text-center sm:text-left">
        <p className="text-xs font-semibold uppercase tracking-[0.14em] text-[var(--cg-color-accent-label)]">
          Gioca da smartphone
        </p>
        <h2 className="text-2xl font-bold">{table.name}</h2>
        <p className="text-sm text-[var(--cg-color-label-secondary)]">
          {playerUrl
            ? 'Inquadra il QR code o inserisci il codice del tavolo nell’app.'
            : 'Inserisci il codice del tavolo nell’app.'}
        </p>
        <p className="text-sm">
          Codice tavolo <strong className="font-mono text-lg tracking-widest">{table.code}</strong>
        </p>
      </div>
    </Card>
  )
}
