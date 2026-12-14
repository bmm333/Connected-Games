import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminMetric, AdminSectionShell } from './AdminSectionShell'

export function StatisticsView() {
  const { catalog, stats } = useConsoleDependencies()
  const [selectedVenueId, setSelectedVenueId] = useState('')

  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues'],
    queryFn: () => catalog.listVenues(),
  })
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: () => catalog.listGameTypes(),
  })

  const selectedVenueIdForQuery = selectedVenueId || venuesQuery.data?.[0]?.id

  const summaryQuery = useQuery({
    queryKey: ['stats', 'venue', selectedVenueIdForQuery],
    queryFn: async () => (await stats.getVenueSummary(selectedVenueIdForQuery!)) ?? null,
    enabled: Boolean(selectedVenueIdForQuery),
  })

  const summary = summaryQuery.data
  const gameTypeNames = new Map((gameTypesQuery.data ?? []).map((gameType) => [
    gameType.id,
    gameType.name,
  ]))

  return (
    <AdminSectionShell title="Statistiche" description="Analizza utilizzo, partite e performance del locale.">
      {venuesQuery.isPending ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento statistiche…</p></Card>
      ) : venuesQuery.isError ? (
        <Card elevated><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare le statistiche del locale.</p></Card>
      ) : venuesQuery.data.length === 0 ? (
        <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun locale disponibile.</p></Card>
      ) : (
        <>
          <label className="block space-y-2 text-sm">
            <span className="font-medium">Locale</span>
            <select
              className="cg-input w-full"
              value={selectedVenueIdForQuery ?? ''}
              onChange={(event) => setSelectedVenueId(event.target.value)}
              aria-label="Seleziona locale"
            >
              {venuesQuery.data.map((venue) => (
                <option key={venue.id} value={venue.id}>{venue.name}</option>
              ))}
            </select>
          </label>
          {summaryQuery.isPending ? (
            <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento riepilogo…</p></Card>
          ) : summaryQuery.isError ? (
            <Card elevated><p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare le statistiche del locale.</p></Card>
          ) : !summary ? (
            <Card elevated><p className="text-sm text-[var(--cg-color-label-secondary)]">Nessuna statistica disponibile per questo locale.</p></Card>
          ) : (
            <>
              <div className="grid gap-4 sm:grid-cols-3">
                <AdminMetric label="Partite giocate" value={String(summary.matches)} detail="Partite completate" />
                <AdminMetric label="Punti totali" value={String(summary.totalPoints)} detail="Somma punti segnati" />
                <AdminMetric label="Durata media" value={`${summary.averageDurationSeconds}s`} detail="Per partita" />
              </div>

              {summary.byGameType.length > 0 && (
                <Card elevated>
                  <h2 className="text-lg font-semibold">Dettaglio per tipologia di gioco</h2>
                  {gameTypesQuery.isError && (
                    <p role="alert" className="mt-2 text-sm text-[var(--cg-color-status-warning)]">
                      Impossibile caricare i nomi delle tipologie.
                    </p>
                  )}
                  <div className="mt-4 space-y-3">
                    {summary.byGameType.map((gameType) => (
                      <div key={gameType.gameTypeId} className="flex items-center justify-between border-b border-[var(--cg-color-border-subtle)] pb-2 text-sm last:border-0">
                        <span>{gameTypeNames.get(gameType.gameTypeId) ?? gameType.gameTypeId}</span>
                        <span>{gameType.matches} partite · {gameType.totalPoints} punti · media {gameType.averageDurationSeconds}s</span>
                      </div>
                    ))}
                  </div>
                </Card>
              )}
            </>
          )}
        </>
      )}
    </AdminSectionShell>
  )
}
