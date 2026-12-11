import { useEffect, useMemo, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import type {
  MatchCompleted,
  MatchEventPublisher,
  MatchRestClient,
  MqttConnectionStatus,
} from '@domain/simulator'
import type {
  LeaderboardEntry,
  StatsRepository,
  VenueStatsSummary,
} from '@domain/stats/StatsRepository'
import {
  getLocalLeaderboard,
  getLocalVenueTotals,
  getReplayMetrics,
  type StoredMatchReplay,
} from '@domain/stats/LocalMatchHistory'
import type { KeyValueStoreUseCases } from '@use-cases/storage/CreateKeyValueStoreUseCases'
import { useNetworkStatus } from '@shared/offline/useNetworkStatus'
import { Badge, ThemeToggle } from '@ui'

const HISTORY_KEY_PREFIX = 'PARTITA_KIOSK_MATCH_HISTORY_V1'
const EMPTY_REPLAYS: readonly StoredMatchReplay[] = []
const leaderboardQueryKey = (venueId: string) => ['stats', 'leaderboard', venueId] as const
const venueSummaryQueryKey = (venueId: string) => ['stats', 'venue-summary', venueId] as const
const historyQueryKey = (venueId: string) => ['kiosk', 'match-history', venueId] as const
const historyStorageKey = (venueId: string) => `${HISTORY_KEY_PREFIX}:${venueId}`

function messageFromError(error: unknown): string {
  return error instanceof Error ? error.message : 'Errore imprevisto'
}

function formatDuration(seconds: number): string {
  const minutes = Math.floor(seconds / 60)
  const remainingSeconds = seconds % 60
  return `${minutes}:${String(remainingSeconds).padStart(2, '0')}`
}

function getResultLabel(replay: StoredMatchReplay): string {
  const { match } = replay
  if (match.reason === 'CANCELLED') return 'Annullata'
  const redScore = match.sides.find((side) => side.side === 'RED')?.score ?? 0
  const blueScore = match.sides.find((side) => side.side === 'BLUE')?.score ?? 0
  const winnerSide = match.winnerSide ??
    (redScore === blueScore ? undefined : redScore > blueScore ? 'RED' : 'BLUE')
  if (!winnerSide) return 'Pareggio'
  return `Vince ${winnerSide === 'RED' ? 'Rosso' : 'Blu'}`
}

function replaySideName(replay: StoredMatchReplay, side: 'RED' | 'BLUE'): string {
  return replay.match.sides.find((entry) => entry.side === side)?.displayName ??
    (side === 'RED' ? 'Rosso' : 'Blu')
}

function StatsTile({ label, value, detail }: {
  label: string
  value: string
  detail: string
}) {
  return (
    <article className="rounded-2xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-secondary-elevated)] p-4 sm:p-5">
      <p className="text-xs font-semibold uppercase tracking-[0.12em] text-[var(--cg-color-label-secondary)]">
        {label}
      </p>
      <p className="mt-2 text-3xl font-bold tabular-nums sm:text-4xl">{value}</p>
      <p className="mt-1 truncate text-xs text-[var(--cg-color-label-tertiary)]">{detail}</p>
    </article>
  )
}

export function StatisticsHistoryView({
  stats,
  matches,
  matchEvents,
  storage,
}: {
  stats: StatsRepository
  matches: Pick<MatchRestClient, 'getMatchTimeline'>
  matchEvents: MatchEventPublisher
  storage: KeyValueStoreUseCases
}) {
  const [searchParams] = useSearchParams()
  const venueId = searchParams.get('venueId') ?? ''
  const networkOnline = useNetworkStatus()
  const queryClient = useQueryClient()
  const [mqttStatus, setMqttStatus] = useState<MqttConnectionStatus>('offline')
  const [realtimeError, setRealtimeError] = useState<string>()
  const venueQuery = venueId ? `?venueId=${encodeURIComponent(venueId)}` : ''

  const leaderboard = useQuery({
    queryKey: venueId ? leaderboardQueryKey(venueId) : ['stats', 'leaderboard', 'missing-venue'],
    queryFn: () => stats.getLeaderboard({ venueId, limit: 20 }),
    enabled: Boolean(venueId),
  })
  const summary = useQuery({
    queryKey: venueId ? venueSummaryQueryKey(venueId) : ['stats', 'venue-summary', 'missing-venue'],
    queryFn: () => stats.getVenueSummary(venueId),
    enabled: Boolean(venueId),
  })
  const history = useQuery({
    queryKey: venueId ? historyQueryKey(venueId) : ['kiosk', 'match-history', 'missing-venue'],
    queryFn: async () => await storage.load<readonly StoredMatchReplay[]>(
      historyStorageKey(venueId),
    ) ?? [],
    enabled: Boolean(venueId),
    staleTime: Infinity,
  })

  useEffect(() => {
    if (!venueId || !history.isSuccess || !networkOnline) return

    let active = true
    let unsubscribeCompleted: (() => Promise<void>) | undefined
    const unsubscribeConnection = matchEvents.subscribeConnectionState(setMqttStatus)

    const handleCompleted = (match: MatchCompleted) => {
      if (match.venueId !== venueId) return

      void (async () => {
        let timeline: Awaited<ReturnType<MatchRestClient['getMatchTimeline']>>
        try {
          timeline = await matches.getMatchTimeline(match.matchId)
          if (timeline === undefined && active) {
            setRealtimeError(`Replay non trovato per la partita ${match.matchId}.`)
          }
        } catch (error) {
          timeline = undefined
          if (active) {
            setRealtimeError(`Replay non disponibile: ${messageFromError(error)}`)
          }
        }

        const replay: StoredMatchReplay = {
          match,
          ...(timeline ? { timeline } : {}),
        }
        const current = queryClient.getQueryData<readonly StoredMatchReplay[]>(
          historyQueryKey(venueId),
        ) ?? []
        const next = [
          replay,
          ...current.filter((entry) => entry.match.matchId !== match.matchId),
        ].sort((left, right) =>
          Date.parse(right.match.endedAt) - Date.parse(left.match.endedAt),
        )

        queryClient.setQueryData(historyQueryKey(venueId), next)
        await storage.save(historyStorageKey(venueId), next)
        await Promise.all([
          queryClient.invalidateQueries({ queryKey: leaderboardQueryKey(venueId) }),
          queryClient.invalidateQueries({ queryKey: venueSummaryQueryKey(venueId) }),
        ])
        if (active && timeline !== undefined) setRealtimeError(undefined)
      })().catch((error: unknown) => {
        if (active) {
          setRealtimeError(`Impossibile salvare il replay: ${messageFromError(error)}`)
        }
      })
    }

    void matchEvents.connect()
      .then(async () => {
        if (!active) return
        unsubscribeCompleted = await matchEvents.subscribeMatchCompleted(handleCompleted)
        if (!active) await unsubscribeCompleted()
      })
      .catch((error: unknown) => {
        if (active) {
          setMqttStatus('error')
          setRealtimeError(`Aggiornamento live non disponibile: ${messageFromError(error)}`)
        }
      })

    return () => {
      active = false
      unsubscribeConnection()
      if (unsubscribeCompleted) {
        void unsubscribeCompleted().catch((error: unknown) => {
          if (active) {
            setRealtimeError(`Impossibile chiudere la sottoscrizione MQTT: ${messageFromError(error)}`)
          }
        })
      }
    }
  }, [history.isSuccess, matchEvents, matches, networkOnline, queryClient, storage, venueId])

  const replays = history.data ?? EMPTY_REPLAYS
  const localTotals = useMemo(() => getLocalVenueTotals(replays), [replays])
  const localLeaderboard = useMemo(() => getLocalLeaderboard(replays), [replays])
  const leaderboardEntries: readonly LeaderboardEntry[] =
    leaderboard.data?.length ? leaderboard.data : localLeaderboard
  const summaryData: VenueStatsSummary | undefined = summary.data
  const totals = summaryData ?? localTotals
  const isLive = networkOnline && mqttStatus === 'connected'

  return (
    <main className="flex h-dvh w-screen flex-col overflow-hidden bg-[var(--cg-color-bg-primary)] p-4 sm:p-6 lg:p-8">
      <header className="mb-4 flex shrink-0 items-center justify-between gap-4 sm:mb-5">
        <div className="min-w-0">
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-[var(--cg-color-accent-label)]">
            Arena · Statistiche
          </p>
          <h1 className="mt-1 truncate text-2xl font-extrabold tracking-tight sm:text-4xl">
            Statistiche &amp; storico partite
          </h1>
          <p className="mt-1 text-xs text-[var(--cg-color-label-secondary)] sm:text-sm">
            {venueId
              ? `Locale ${venueId} · classifica API e replay acquisiti da questa postazione`
              : 'Seleziona il locale aggiungendo venueId all’indirizzo'}
          </p>
        </div>
        <div className="flex shrink-0 items-center gap-3">
          <Badge tone={isLive ? 'success' : 'warning'}>
            {!networkOnline
              ? 'Offline'
              : mqttStatus === 'connected'
                ? 'Live'
                : mqttStatus === 'connecting' || mqttStatus === 'reconnecting'
                  ? 'Connessione…'
                  : 'Dati salvati'}
          </Badge>
          <ThemeToggle />
          <Link to={`/attract${venueQuery}`} className="cg-button cg-button-secondary hidden sm:inline-flex">
            Schermata iniziale
          </Link>
        </div>
      </header>

      {!venueId ? (
        <section className="grid min-h-0 flex-1 place-items-center rounded-2xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-secondary-elevated)] p-8 text-center">
          <div>
            <h2 className="text-2xl font-bold">Locale non selezionato</h2>
            <p className="mt-3 max-w-xl text-[var(--cg-color-label-secondary)]">
              Apri questa schermata con un identificativo venue, ad esempio
              {' '}<code>?venueId=&lt;uuid&gt;</code>, per caricare statistiche e classifica.
            </p>
          </div>
        </section>
      ) : (
        <>
          {(leaderboard.isError || summary.isError || history.isError || realtimeError) && (
            <p role="alert" className="mb-3 shrink-0 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-2 text-sm text-[var(--cg-color-status-warning)]">
              {realtimeError ??
                'Connessione ai servizi non riuscita: mostro i dati disponibili in cache.'}
            </p>
          )}

          <section aria-label="Riepilogo statistiche" className="mb-4 grid shrink-0 grid-cols-2 gap-3 sm:mb-5 sm:grid-cols-4">
            <StatsTile
              label="Partite concluse"
              value={String(totals.matches)}
              detail={summaryData ? 'Totale del locale' : 'Replay salvati localmente'}
            />
            <StatsTile
              label="Punti giocati"
              value={String(totals.totalPoints)}
              detail={summaryData ? 'Totale del locale' : 'Esclusi gli annullamenti'}
            />
            <StatsTile
              label="Durata media"
              value={formatDuration(totals.averageDurationSeconds)}
              detail="Minuti : secondi"
            />
            <StatsTile
              label="Replay disponibili"
              value={String(replays.length)}
              detail="Acquisiti da questo kiosk"
            />
          </section>

          <div className="grid min-h-0 flex-1 grid-cols-1 grid-rows-[minmax(0,0.9fr)_minmax(0,1.1fr)] gap-4 lg:grid-cols-[minmax(0,0.85fr)_minmax(0,1.15fr)] lg:grid-rows-1">
            <section aria-labelledby="leaderboard-title" className="flex min-h-0 flex-col overflow-hidden rounded-2xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-secondary-elevated)]">
              <header className="flex shrink-0 items-center justify-between gap-3 border-b border-[var(--cg-color-border-subtle)] px-4 py-3 sm:px-5">
                <div>
                  <h2 id="leaderboard-title" className="text-lg font-bold sm:text-xl">Classifica</h2>
                  <p className="text-xs text-[var(--cg-color-label-secondary)]">
                    {leaderboard.data?.length ? 'Statistiche aggregate del servizio' : 'Calcolata dai replay locali'}
                  </p>
                </div>
                <Link to={`/leaderboard${venueQuery}`} className="text-sm font-semibold text-[var(--cg-color-accent-label)]">
                  Apri classifica
                </Link>
              </header>
              <div className="min-h-0 flex-1 overflow-auto">
                {leaderboard.isPending && !leaderboardEntries.length ? (
                  <p role="status" className="p-5 text-sm text-[var(--cg-color-label-secondary)]">
                    Caricamento classifica…
                  </p>
                ) : leaderboardEntries.length === 0 ? (
                  <p className="p-5 text-sm text-[var(--cg-color-label-secondary)]">
                    Nessun risultato disponibile per questo locale.
                  </p>
                ) : (
                  <table className="w-full text-left text-sm">
                    <thead className="sticky top-0 bg-[var(--cg-color-bg-secondary-elevated)] text-xs uppercase tracking-wider text-[var(--cg-color-label-tertiary)]">
                      <tr>
                        <th className="px-4 py-3">Pos.</th>
                        <th className="px-2 py-3">Giocatore</th>
                        <th className="px-2 py-3 text-right">V</th>
                        <th className="px-4 py-3 text-right">Diff.</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-[var(--cg-color-border-subtle)]">
                      {leaderboardEntries.slice(0, 20).map((entry) => (
                        <tr key={entry.participantId}>
                          <td className="px-4 py-3 font-mono text-[var(--cg-color-label-secondary)]">
                            #{entry.rank}
                          </td>
                          <td className="max-w-0 truncate px-2 py-3 font-semibold">
                            {entry.displayName ?? entry.participantId}
                          </td>
                          <td className="px-2 py-3 text-right font-mono">{entry.wins}</td>
                          <td className="px-4 py-3 text-right font-mono">
                            {entry.pointsFor - entry.pointsAgainst}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>
            </section>

            <section aria-labelledby="history-title" className="flex min-h-0 flex-col overflow-hidden rounded-2xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-secondary-elevated)]">
              <header className="flex shrink-0 items-center justify-between gap-3 border-b border-[var(--cg-color-border-subtle)] px-4 py-3 sm:px-5">
                <div>
                  <h2 id="history-title" className="text-lg font-bold sm:text-xl">Partite concluse</h2>
                  <p className="text-xs text-[var(--cg-color-label-secondary)]">
                    Storico locale · {replays.length} replay
                  </p>
                </div>
                {history.isFetching && (
                  <span role="status" className="text-xs text-[var(--cg-color-label-secondary)]">
                    Aggiornamento…
                  </span>
                )}
              </header>
              <div className="min-h-0 flex-1 space-y-3 overflow-auto p-3 sm:p-4">
                {history.isPending ? (
                  <p role="status" className="p-3 text-sm text-[var(--cg-color-label-secondary)]">
                    Caricamento replay salvati…
                  </p>
                ) : replays.length === 0 ? (
                  <p className="rounded-xl border border-dashed border-[var(--cg-color-border-subtle)] p-5 text-sm text-[var(--cg-color-label-secondary)]">
                    Nessun replay acquisito. I match completati saranno archiviati mentre questo kiosk è connesso.
                  </p>
                ) : replays.map((replay) => {
                  const red = replay.match.sides.find((side) => side.side === 'RED')
                  const blue = replay.match.sides.find((side) => side.side === 'BLUE')
                  const metrics = getReplayMetrics(replay)
                  return (
                    <article
                      key={replay.match.matchId}
                      className="rounded-xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-primary)] p-3 sm:p-4"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="truncate text-xs text-[var(--cg-color-label-tertiary)]">
                            {new Date(replay.match.endedAt).toLocaleString()}
                            {' · Tavolo '}
                            {replay.match.tableId.slice(0, 8)}
                          </p>
                          <h3 className="mt-1 truncate text-sm font-bold sm:text-base">
                            {replay.match.mode === 'TEAM' ? 'Squadre' : 'Singoli'}
                            {' · '}
                            {getResultLabel(replay)}
                          </h3>
                        </div>
                        <Badge tone={replay.match.reason === 'CANCELLED' ? 'warning' : 'neutral'}>
                          {replay.match.reason === 'CANCELLED' ? 'Annullata' : replay.match.reason === 'TIME_EXPIRED' ? 'Tempo' : 'Conclusa'}
                        </Badge>
                      </div>
                      <div className="mt-3 grid grid-cols-[1fr_auto_1fr] items-center gap-2 text-center">
                        <div className="min-w-0">
                          <p className="truncate text-xs text-[var(--cg-color-label-secondary)]">
                            {replaySideName(replay, 'RED')}
                          </p>
                          <p className="text-2xl font-extrabold tabular-nums text-red-400">
                            {red?.score ?? 0}
                          </p>
                        </div>
                        <span className="text-sm text-[var(--cg-color-label-tertiary)]">—</span>
                        <div className="min-w-0">
                          <p className="truncate text-xs text-[var(--cg-color-label-secondary)]">
                            {replaySideName(replay, 'BLUE')}
                          </p>
                          <p className="text-2xl font-extrabold tabular-nums text-blue-400">
                            {blue?.score ?? 0}
                          </p>
                        </div>
                      </div>
                      <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 border-t border-[var(--cg-color-border-subtle)] pt-2 text-xs text-[var(--cg-color-label-secondary)]">
                        <span>Durata {formatDuration(metrics.durationSeconds)}</span>
                        {replay.timeline ? (
                          <>
                            <span>Cambi di vantaggio {metrics.leadChanges}</span>
                            <span>
                              Striscia max {metrics.longestStreak
                                ? `${replaySideName(replay, metrics.longestStreak.side)} ×${metrics.longestStreak.length}`
                                : '—'}
                            </span>
                          </>
                        ) : (
                          <span>Replay dettagliato non disponibile</span>
                        )}
                      </div>
                    </article>
                  )
                })}
                <p className="px-2 pb-2 text-xs text-[var(--cg-color-label-tertiary)]">
                  Il broker non conserva gli eventi: lo storico parte dai match ricevuti da questo kiosk.
                </p>
              </div>
            </section>
          </div>
        </>
      )}
    </main>
  )
}
