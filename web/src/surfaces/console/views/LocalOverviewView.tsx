import { Badge, Card } from '@ui'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

export function LocalOverviewView() {
  const catalog = useConsoleCatalogTables()

  if (catalog.isPending) {
    return <AdminSectionShell title="Panoramica locale" description="Stato dei locali e tavoli dal Catalog.">Caricamento…</AdminSectionShell>
  }
  if (catalog.isError) {
    return <AdminSectionShell title="Panoramica locale" description="Stato dei locali e tavoli dal Catalog.">Impossibile caricare i dati del Catalog.</AdminSectionShell>
  }

  const tables = catalog.data.tables
  const venueCount = catalog.data.venues.length
  const occupied = tables.filter(({ table }) => table.status === 'OCCUPIED').length
  const unavailable = tables.filter(({ table }) =>
    table.status === 'OFFLINE' || table.status === 'MAINTENANCE',
  ).length
  return (
    <AdminSectionShell title="Panoramica locale" description="Stato dei locali e tavoli dal Catalog.">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <AdminMetric label="Locali" value={String(venueCount)} detail="Dal Catalog" />
        <AdminMetric label="Tavoli" value={String(tables.length)} detail="Dal Catalog" />
        <AdminMetric label="Occupati" value={String(occupied)} detail="Partite segnalate dal Catalog" />
        <AdminMetric label="Non disponibili" value={String(unavailable)} detail="Offline o manutenzione" />
      </div>
      <Card elevated className="flex items-center justify-between">
        <div>
          <h2 className="text-lg font-semibold">Catalogo aggiornato</h2>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">I dati sono forniti dai servizi Catalog.</p>
        </div>
        <Badge tone="success">Connesso</Badge>
      </Card>
    </AdminSectionShell>
  )
}
