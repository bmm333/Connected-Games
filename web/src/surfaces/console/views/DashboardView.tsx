import { Link } from 'react-router'
import { Badge, Card, ThemeToggle } from '@ui'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'

export function DashboardView() {
  const catalog = useConsoleCatalogTables()

  const tables = catalog.data?.tables ?? []
  const occupiedTables = tables.filter(({ table }) => table.status === 'OCCUPIED').length
  const unavailableTables = tables.filter(({ table }) =>
    table.status === 'OFFLINE' || table.status === 'MAINTENANCE',
  ).length

  const stats = [
    {
      label: 'Locali',
      value: catalog.isPending ? '…' : catalog.isError ? 'Errore' : String(catalog.data?.venues.length ?? 0),
      change: 'Dal Catalog',
    },
    {
      label: 'Tavoli',
      value: catalog.isPending ? '…' : catalog.isError ? '—' : String(tables.length),
      change: 'Dal Catalog',
    },
    {
      label: 'Tavoli occupati',
      value: catalog.isPending ? '…' : catalog.isError ? '—' : String(occupiedTables),
      change: 'Tavoli occupati',
    },
    {
      label: 'Tavoli non disponibili',
      value: catalog.isPending ? '…' : catalog.isError ? '—' : String(unavailableTables),
      change: 'Offline o manutenzione',
    },
  ]

  return (
    <div className="space-y-8">
      <header className="flex items-start justify-between">
        <div>
          <h1 className="text-3xl font-bold tracking-tight">Console di Amministrazione</h1>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            Controllo globale dell'ecosistema Connected Games
          </p>
        </div>
        <ThemeToggle />
      </header>

      <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
        {stats.map((s) => (
          <Card elevated key={s.label}>
            <span className="text-xs uppercase text-[var(--cg-color-label-secondary)] font-medium">{s.label}</span>
            <div className="text-3xl font-mono font-bold mt-2 text-[var(--cg-color-label-primary)]">{s.value}</div>
            <Badge tone="neutral" className="mt-1">{s.change}</Badge>
          </Card>
        ))}
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        <Card elevated>
          <h2 className="text-xl font-semibold mb-2">Gestione Tornei</h2>
          <p className="text-sm text-[var(--cg-color-label-secondary)] mb-4">
            Consulta tornei, iscrizioni, partite e classifiche.
          </p>
          <Link
            to="/tournaments"
            className="cg-button cg-button-primary inline-flex items-center"
          >
            Apri Gestore Tornei →
          </Link>
        </Card>

        <Card elevated>
          <h2 className="text-xl font-semibold mb-2">Monitoraggio Dispositivi</h2>
          <p className="text-sm text-[var(--cg-color-label-secondary)] mb-4">
            L'inventario e i comandi richiedono API non ancora esposte dal backend.
          </p>
          <Link
            to="/devices"
            className="cg-button cg-button-secondary inline-flex items-center"
          >
            Verifica Dispositivi →
          </Link>
        </Card>
      </div>
      {catalog.isError && (
        <Card elevated>
          <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
            Impossibile caricare il riepilogo Catalog.
          </p>
        </Card>
      )}
    </div>
  )
}
