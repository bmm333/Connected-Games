import { useQuery } from '@tanstack/react-query'
import { gameRules } from '@domain/catalog/gameRules'
import { Button, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { useConsoleCatalogTables } from '../hooks/useConsoleCatalogTables'
import { AdminSectionShell } from './AdminSectionShell'

export function GameTypesView() {
  const { catalog } = useConsoleDependencies()
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: () => catalog.listGameTypes(),
  })
  const tablesQuery = useConsoleCatalogTables()
  const installedTables = (gameTypeId: string) => {
    if (tablesQuery.isPending) return '…'
    if (tablesQuery.isError) return '—'
    const tables = tablesQuery.data.tables.filter(({ table }) => table.gameTypeId === gameTypeId)
    const venues = new Set(tables.map(({ venue }) => venue.id)).size
    return tables.length === 0 ? 'Nessuno' : `${tables.length} in ${venues} ${venues === 1 ? 'locale' : 'locali'}`
  }

  return (
    <AdminSectionShell title="Tipi di gioco">
      {gameTypesQuery.isPending ? (
        <Card elevated><p role="status">Caricamento tipi di gioco…</p></Card>
      ) : gameTypesQuery.isError ? (
        <Card elevated className="space-y-3">
          <p role="alert">{gameTypesQuery.error.message || 'Impossibile caricare i tipi di gioco.'}</p>
          <Button type="button" variant="secondary" onClick={() => void gameTypesQuery.refetch()}>
            Riprova
          </Button>
        </Card>
      ) : gameTypesQuery.data.length === 0 ? (
        <Card elevated><p role="status">Nessun tipo di gioco disponibile.</p></Card>
      ) : (
        <ul className="grid gap-4 sm:grid-cols-2">
          {gameTypesQuery.data.map((gameType) => (
            <li key={gameType.id}>
              <Card elevated className="space-y-2">
                <h2 className="text-lg font-semibold">{gameType.name}</h2>
                <dl className="space-y-1 text-sm text-[var(--cg-color-label-secondary)]">
                  <div className="flex justify-between gap-3">
                    <dt>Modalità</dt>
                    <dd>{gameType.mode === 'TEAM' ? 'Squadre' : 'Individuale'}</dd>
                  </div>
                  <div className="flex justify-between gap-3">
                    <dt>Partecipanti per lato</dt>
                    <dd>{gameType.participantsPerSide}</dd>
                  </div>
                  <div className="flex justify-between gap-3">
                    <dt>{gameRules(gameType).resultOnly ? 'Risultato' : 'Punti per vincere'}</dt>
                    <dd>{gameRules(gameType).resultOnly ? 'Vittoria o patta' : gameType.pointsToWin}</dd>
                  </div>
                  <div className="flex justify-between gap-3">
                    <dt>Tavoli installati</dt>
                    <dd>{installedTables(gameType.id)}</dd>
                  </div>
                </dl>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </AdminSectionShell>
  )
}
