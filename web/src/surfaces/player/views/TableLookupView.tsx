import { Link, useParams, useSearchParams } from 'react-router'
import { Card, PageHeader } from '@ui'
import { TableSeatCard } from '../components/TableSeatCard'
import { useResolveTableByCode } from '../hooks/useResolveTableByCode'

const BACK = { to: '/lobby', label: 'Torna alla lobby' }

export function TableLookupView() {
  const { code = '' } = useParams()
  const joinCode = useSearchParams()[0].get('join') || undefined
  const lookup = useResolveTableByCode(code)

  if (lookup.isPending) {
    return <div className="cg-mobile-page"><p role="status">Caricamento tavolo…</p></div>
  }
  if (lookup.isError) {
    return (
      <div className="cg-mobile-page space-y-6">
        <PageHeader back={BACK} title="Tavolo non trovato" />
        <Card elevated className="space-y-4">
          <p role="alert">Impossibile trovare il tavolo.</p>
          <p className="text-[var(--cg-color-label-secondary)]">
            Controlla il codice stampato sotto il QR e riprova.
          </p>
          <Link className="cg-button cg-button-primary" to="/scan-table">Inserisci un altro codice</Link>
        </Card>
      </div>
    )
  }

  const { venue, table, gameType } = lookup.data
  return (
    <div className="cg-mobile-page space-y-6">
      <PageHeader back={BACK} title={venue.name} description={`${table.name} · ${gameType.name}`} />
      <TableSeatCard key={table.id} table={table} joinCode={joinCode} />
      <Link className="cg-button cg-button-primary w-full" to={`/match/${table.id}`} state={{ tableName: table.name }}>
        Guarda la partita
      </Link>
    </div>
  )
}
