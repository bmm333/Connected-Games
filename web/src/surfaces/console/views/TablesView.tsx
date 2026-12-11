import { useState } from 'react'
import { Badge, Card, Input } from '@ui'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

export function TablesView() {
  const [filter, setFilter] = useState('')
  const [page, setPage] = useState(1)
  const catalog = useConsoleCatalogTables()
  const filteredTables = (catalog.data?.tables ?? []).filter(({ venue, table }) => {
    const search = filter.trim().toLocaleLowerCase()
    return search === '' ||
      table.name.toLocaleLowerCase().includes(search) ||
      table.code.toLocaleLowerCase().includes(search) ||
      venue.name.toLocaleLowerCase().includes(search)
  })
  const pageSize = 20
  const totalRows = filteredTables.length
  const pageRows = filteredTables.slice((page - 1) * pageSize, page * pageSize)

  return (
    <AdminSectionShell title="Tavoli" description="Gestisci le postazioni e lo stato dei giochi installati.">
      <div className="grid gap-4 sm:grid-cols-3">
        <AdminMetric label="Postazioni totali" value={catalog.isPending ? '…' : catalog.isError ? '—' : String(totalRows)} detail="Dal Catalog" />
        <AdminMetric label="Visualizzate" value={catalog.isPending ? '…' : String(pageRows.length)} detail={`Pagina ${page}`} />
        <AdminMetric label="Filtro attivo" value={filter.trim() || 'Nessuno'} detail="Ricerca per nome" />
      </div>
      <Input value={filter} onChange={(event) => { setFilter(event.target.value); setPage(1) }} placeholder="Filtra tavoli…" aria-label="Filtra tavoli" />
      <Card elevated className="overflow-x-auto p-0">
        {catalog.isPending ? <p className="p-6">Caricamento…</p> : catalog.isError ? <p role="alert" className="p-6">Impossibile caricare i tavoli dal Catalog.</p> : pageRows.length === 0 ? <p className="p-6">Nessun tavolo corrisponde al filtro.</p> : <table className="w-full min-w-[600px] text-left text-sm">
          <thead className="border-b border-[var(--cg-color-border-subtle)] text-[var(--cg-color-label-secondary)]">
            <tr>
              <th className="p-4">Tavolo</th>
              <th className="p-4">Locale</th>
              <th className="p-4">Codice</th>
              <th className="p-4">Stato</th>
              <th className="p-4 text-right">ID</th>
            </tr>
          </thead>
          <tbody>
            {pageRows.map(({ venue, table }) => (
              <tr key={table.id} className="border-b border-[var(--cg-color-border-subtle)] last:border-0">
                <td className="p-4">{table.name}</td>
                <td className="p-4">{venue.name}</td>
                <td className="p-4 font-mono">{table.code}</td>
                <td className="p-4"><Badge>{table.status}</Badge></td>
                <td className="p-4 text-right"><Badge>{table.id}</Badge></td>
              </tr>
            ))}
          </tbody>
        </table>}
      </Card>
      <div className="flex items-center justify-between text-sm">
        <span>{totalRows} risultati</span>
        <button type="button" disabled={page === 1} onClick={() => setPage((current) => current - 1)}>Pagina precedente</button>
        <button type="button" disabled={page * pageSize >= totalRows} onClick={() => setPage((current) => current + 1)}>Pagina successiva</button>
      </div>
    </AdminSectionShell>
  )
}
