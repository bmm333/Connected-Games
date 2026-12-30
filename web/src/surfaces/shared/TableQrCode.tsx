import { QRCodeSVG } from 'qrcode.react'
import type { Table } from '@domain/catalog/TableLookup'
import { playerTableUrl } from '@shared/communication/config'

/**
 * The QR code that a player scans to open the table on the phone. ADR013: it holds the full address of the
 * player surface, never one relative to this page, which is served by the hub of the venue.
 */
export function TableQrCode({ table, playerUrl, joinCode }: {
  table: Pick<Table, 'name' | 'code'>
  playerUrl: string
  joinCode?: string
}) {
  return (
    <div className="shrink-0 bg-white p-1.5">
      <QRCodeSVG
        value={playerTableUrl(playerUrl, table.code, joinCode)}
        className="h-32 w-32"
        marginSize={1}
        title={`QR code del tavolo ${table.name}`}
      />
    </div>
  )
}
