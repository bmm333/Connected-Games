import { Link } from 'react-router'
import { Card } from '@ui'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

export function DashboardView() {
  const catalog = useConsoleCatalogTables()
  const tables = catalog.data?.tables ?? []
  const show = (value: number) => catalog.isPending ? '…' : catalog.isError ? '—' : String(value)

  return (
    <AdminSectionShell title="Console di amministrazione">
      {catalog.isError && (
        <Card elevated>
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            Impossibile caricare il riepilogo di locali e tavoli.
          </p>
        </Card>
      )}
      <div className="cg-metrics">
        <AdminMetric label="Locali" value={show(catalog.data?.venues.length ?? 0)} />
        <AdminMetric label="Tavoli" value={show(tables.length)} />
        <AdminMetric
          label="Tavoli occupati"
          value={show(tables.filter(({ table }) => table.status === 'OCCUPIED').length)}
        />
        <AdminMetric
          label="Tavoli non disponibili"
          value={show(tables.filter(({ table }) =>
            table.status === 'OFFLINE' || table.status === 'MAINTENANCE').length)}
          detail="Offline o manutenzione"
        />
      </div>
      <div className="flex flex-wrap gap-3">
        <Link to="/tournaments" className="cg-button cg-button-primary">Tornei</Link>
        <Link to="/devices" className="cg-button cg-button-secondary">Dispositivi</Link>
      </div>
    </AdminSectionShell>
  )
}
