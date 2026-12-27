import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { House } from 'lucide-react'
import { Link, useSearchParams } from 'react-router'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import {
  observeGoals,
  type Match,
  type MatchRestClient,
  type MatchSseClient,
  type MatchStreamStatus,
  type ObservedGoals,
} from '@domain/simulator'
import { MatchEventFeed } from '@match/ui/MatchEventFeed'
import { MatchScoreboard } from '@match/ui/MatchScoreboard'
import { useNetworkStatus } from '@shared/offline/useNetworkStatus'
import { useGameRules } from '@surfaces/shared/useGameRules'
import { useMatchGoals } from '@surfaces/shared/useMatchGoals'
import { ThemeToggle } from '@ui'
import { TableQrCard } from '../components/TableQrCard'

const LAST_GOALS = 5

export function LiveDisplayView({
  matches,
  catalog,
  venueId,
  playerUrl,
}: {
  // Without the timeline the page shows only the goals scored while it is open.
  matches: MatchSseClient & Partial<Pick<MatchRestClient, 'getMatchTimeline'>>
  // With these the page shows the QR code of the table; without them, only the score.
  catalog?: Pick<SimulatorCatalogRepository, 'listTables'> & Partial<Pick<SimulatorCatalogRepository, 'listGameTypes'>>
  venueId?: string
  playerUrl?: string
}) {
  const [searchParams] = useSearchParams()
  const tableId = searchParams.get('tableId') ?? ''
  const networkOnline = useNetworkStatus()
  const [snapshot, setSnapshot] = useState<{
    tableId: string
    match?: Match
    observed?: ObservedGoals
    loading: boolean
  }>({ tableId: '', loading: false })
  const [streamStatus, setStreamStatus] = useState<{
    tableId: string
    status: MatchStreamStatus
  }>({ tableId: '', status: 'disconnected' })

  useEffect(() => {
    let cancelled = false
    if (!tableId) return

    const unsubscribe = matches.subscribe(
      tableId,
      (nextMatch) => {
        if (cancelled) return
        const seenAt = new Date().toISOString()
        setSnapshot((current) => ({
          tableId,
          match: nextMatch,
          observed: observeGoals(current.observed, nextMatch, seenAt),
          loading: false,
        }))
      },
      (status) => {
        if (cancelled) return
        setStreamStatus({ tableId, status })
        if (status === 'connected' || status === 'error') {
          setSnapshot((current) => current.tableId === tableId && current.match
            ? current
            : { tableId, loading: false })
        }
      },
    )

    return () => {
      cancelled = true
      unsubscribe()
    }
  }, [matches, tableId])

  const loading = Boolean(tableId) && (
    snapshot.tableId !== tableId || snapshot.loading
  )
  const match = snapshot.tableId === tableId ? snapshot.match : undefined
  const feed = useMatchGoals(matches, match, snapshot.observed)
  const tableVenueId = venueId ?? match?.venueId
  const tablesQuery = useQuery({
    queryKey: ['catalog', 'tables', tableVenueId],
    queryFn: () => catalog!.listTables(tableVenueId!),
    enabled: Boolean(catalog && tableVenueId),
  })
  const rulesOf = useGameRules(catalog)
  const { point } = rulesOf(match?.gameTypeId)
  const resultOnly = match?.pointsToWin === 1
  const tableName = tablesQuery.data?.find((table) => table.id === tableId)?.name

  const error = streamStatus.tableId === tableId && streamStatus.status === 'error'
    ? 'Impossibile connettersi al flusso live.'
    : undefined
  const connection = !networkOnline
    ? 'disconnected'
    : streamStatus.tableId === tableId
      ? streamStatus.status
      : tableId ? 'connecting' : 'disconnected'
  const final = match?.status === 'COMPLETED' || match?.status === 'CANCELLED'
  const offline = !networkOnline || connection === 'error' ||
    Boolean(match && connection !== 'connected')
  const homeVenueId = searchParams.get('venueId')

  const status = !networkOnline
    ? 'Offline'
    : error
      ? 'Errore live'
      : !match && !loading
        ? 'In attesa'
        : connection === 'connecting'
          ? 'Connessione…'
          : connection === 'retrying'
            ? 'Riconnessione…'
            : connection === 'disconnected'
              ? 'Disconnesso'
              : final
                ? match.status === 'CANCELLED' ? 'Annullata' : 'Finale'
                : 'In diretta'

  return (
    <main className="cg-board">
      {match ? (
        <MatchScoreboard match={match} />
      ) : (
        <section className="cg-board-empty">
          {loading ? (
            <p role="status">Caricamento partita…</p>
          ) : error ? (
            <p role="alert">{error}</p>
          ) : !tableId ? (
            <p>Seleziona un tavolo aggiungendo `?tableId=…` all’URL.</p>
          ) : (
            <p>Nessuna partita attiva per questo tavolo.</p>
          )}
        </section>
      )}

      <aside className="cg-board-side">
        <header className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h1 className="text-2xl font-bold">{tableName ?? 'Tavolo'}</h1>
            <p className={offline ? 'text-[var(--cg-color-status-warning)]' : undefined}>{status}</p>
            {match && !final && !resultOnly && <p>Si vince a {match.pointsToWin} punti</p>}
          </div>
          <div className="flex">
            <ThemeToggle />
            <Link
              to={homeVenueId ? `/attract?venueId=${encodeURIComponent(homeVenueId)}` : '/attract'}
              className="cg-theme-toggle"
              aria-label="Torna alla schermata iniziale"
            >
              <House size={18} aria-hidden="true" />
            </Link>
          </div>
        </header>
        {match && error && <p role="alert" className="text-[var(--cg-color-status-warning)]">{error}</p>}
        {match && !resultOnly && (
          <section className="cg-card cg-board-goals" aria-labelledby="goals-title">
            <h2 id="goals-title" className="text-xl font-bold">Ultimi {point.many}</h2>
            {feed.goals.length > 0 ? (
              <MatchEventFeed match={match} goals={feed.goals} limit={LAST_GOALS} point={point} />
            ) : (
              <p className="mt-2 text-[var(--cg-color-label-secondary)]">
                {feed.isPending
                  ? `Caricamento dei ${point.many}…`
                  : feed.missing > 0
                    ? `I prossimi ${point.many} compariranno qui.`
                    : `Ancora nessun ${point.one}.`}
              </p>
            )}
          </section>
        )}
        {catalog && tableId && (
          <TableQrCard catalog={catalog} venueId={tableVenueId} tableId={tableId} playerUrl={playerUrl} />
        )}
      </aside>
    </main>
  )
}
