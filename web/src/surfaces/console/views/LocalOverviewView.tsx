import { Link } from 'react-router'
import { TABLE_STATUS_LABELS, TABLE_STATUS_TONES } from '@shared/lib/tableStatus'
import { Badge, Card } from '@ui'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

export function LocalOverviewView() {
  const catalog = useConsoleCatalogTables()

  if (catalog.isPending) {
    return <AdminSectionShell title="Panoramica">Caricamento…</AdminSectionShell>
  }
  if (catalog.isError) {
    return <AdminSectionShell title="Panoramica">Impossibile caricare locali e tavoli.</AdminSectionShell>
  }

  const tables = catalog.data.tables
  const venueCount = catalog.data.venues.length
  const occupied = tables.filter(({ table }) => table.status === 'OCCUPIED').length
  const unavailable = tables.filter(({ table }) =>
    table.status === 'OFFLINE' || table.status === 'MAINTENANCE',
  ).length
  return (
    <AdminSectionShell title="Panoramica">
      <div className="cg-metrics">
        <AdminMetric label="Locali" value={String(venueCount)} />
        <AdminMetric label="Tavoli" value={String(tables.length)} />
        <AdminMetric label="Occupati" value={String(occupied)} />
        <AdminMetric label="Non disponibili" value={String(unavailable)} detail="Offline o manutenzione" />
      </div>
      <Card elevated>
        <div className="flex items-center justify-between gap-4">
          <h2 className="text-lg font-semibold">Tavoli</h2>
          <Link to="/live" className="cg-button cg-button-secondary">Partite live</Link>
        </div>
        {tables.length === 0 ? (
          <p className="mt-3 text-[var(--cg-color-label-secondary)]">Nessun tavolo installato.</p>
        ) : (
          <ul className="mt-3 divide-y divide-[var(--cg-color-border-subtle)]">
            {tables.slice(0, 10).map(({ venue, table }) => (
              <li key={table.id} className="flex items-center justify-between gap-3 py-3">
                <span className="min-w-0">
                  <span className="block font-medium">{table.name}</span>
                  <span className="block text-sm text-[var(--cg-color-label-secondary)]">{venue.name}</span>
                </span>
                <Badge tone={TABLE_STATUS_TONES[table.status]}>{TABLE_STATUS_LABELS[table.status]}</Badge>
              </li>
            ))}
          </ul>
        )}
        {tables.length > 10 && (
          <Link to="/tables" className="cg-back-link">Vedi tutti i {tables.length} tavoli</Link>
        )}
      </Card>
    </AdminSectionShell>
  )
}
