import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { gameRules } from '@domain/catalog/gameRules'
import { Card, PageHeader } from '@ui'
import { getPlayerDependencies } from '../composition-root'
import { useResolveTableByCode } from '../hooks/useResolveTableByCode'

const dependencies = getPlayerDependencies()

const BACK = { to: '/lobby', label: 'Torna alla lobby' }

export function TableLookupView() {
  const { code = '' } = useParams()
  const lookup = useResolveTableByCode(code)
  const resultOnly = lookup.data !== undefined && gameRules(lookup.data.gameType).resultOnly
  // A chess board usually has no hub, so there is nothing to watch: offer the match only when there is one.
  const matchQuery = useQuery({
    queryKey: ['match', 'current', lookup.data?.table.id],
    queryFn: async () => (await dependencies.matches.getCurrentMatch(lookup.data!.table.id)) ?? null,
    enabled: resultOnly,
  })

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
      {!resultOnly || matchQuery.data ? (
        <Link className="cg-button cg-button-primary w-full" to={`/match/${table.id}`}>
          Guarda la partita
        </Link>
      ) : matchQuery.isPending ? (
        <p role="status">Caricamento tavolo…</p>
      ) : (
        <p className="text-[var(--cg-color-label-secondary)]">
          Questo tavolo non ha una partita da seguire in diretta. I risultati dei tornei li inserisce chi gestisce il locale.
        </p>
      )}
    </div>
  )
}
