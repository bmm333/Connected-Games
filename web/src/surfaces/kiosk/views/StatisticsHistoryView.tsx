import { useEffect, useMemo, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import type {
  MatchCompleted,
  MatchEventPublisher,
  MqttConnectionStatus,
} from '@domain/simulator'
import type {
  LeaderboardEntry,
  ParticipantMatch,
  StatsRepository,
  VenueStatsSummary,
} from '@domain/stats/StatsRepository'
import {
  getLocalLeaderboard,
  getParticipantHistoryLeaderboard,
  getReplayMetrics,
  getUniqueParticipantMatches,
  type ParticipantHistoryEntry,
  type StoredMatchReplay,
} from '@domain/stats/LocalMatchHistory'
import { loadVenueMatchHistory } from '@use-cases/stats/LoadVenueMatchHistory'
import type { KeyValueStoreUseCases } from '@use-cases/storage/CreateKeyValueStoreUseCases'
import { useNetworkStatus } from '@shared/offline/useNetworkStatus'
import { Badge, ThemeToggle } from '@ui'

const HISTORY_KEY_PREFIX = 'PARTITA_KIOSK_MATCH_HISTORY_V1'
const PARTICIPANT_HISTORY_KEY_PREFIX = 'PARTITA_KIOSK_PARTICIPANT_HISTORY_V1'
const EMPTY_REPLAYS: readonly StoredMatchReplay[] = []
const EMPTY_PARTICIPANT_HISTORY: readonly ParticipantHistoryEntry[] = []
const leaderboardQueryPrefix = (venueId: string) => ['stats', 'leaderboard', venueId] as const
const leaderboardQueryKey = (venueId: string) => [...leaderboardQueryPrefix(venueId), 100] as const
const venueSummaryQueryKey = (venueId: string) => ['stats', 'venue-summary', venueId] as const
const historyQueryKey = (venueId: string) => ['kiosk', 'match-history', venueId] as const
const historyStorageKey = (venueId: string) => `${HISTORY_KEY_PREFIX}:${venueId}`
const participantHistoryQueryKey = (venueId: string) =>
  ['stats', 'venue-participant-history', venueId] as const
const participantHistoryStorageKey = (venueId: string) =>
  `${PARTICIPANT_HISTORY_KEY_PREFIX}:${venueId}`

interface ParticipantHistorySnapshot {
  readonly entries: readonly ParticipantHistoryEntry[]
  readonly updatedAt: string
  readonly warning?: string
}

interface MatchHistoryRow {
  readonly matchId: string
  readonly endedAt: string
  readonly tableId: string
  readonly redName: string
  readonly blueName: string
  readonly redScore: number
  readonly blueScore: number
  readonly durationSeconds: number
  readonly resultLabel: string
  readonly cancelled: boolean
  readonly replay?: StoredMatchReplay
}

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

function participantHistoryRow(entry: ParticipantHistoryEntry): MatchHistoryRow {
  const { match } = entry
  const participantName = entry.participantDisplayName ?? entry.participantId
  const opponentName = match.opponentDisplayName ?? 'Avversario'
  const redName = match.side === 'RED' ? participantName : opponentName
  const blueName = match.side === 'BLUE' ? participantName : opponentName
  const resultLabel = match.result === 'DRAW'
    ? 'Pareggio'
    : match.result === 'WIN'
      ? `Vince ${match.side === 'RED' ? 'Rosso' : 'Blu'}`
      : `Vince ${match.side === 'RED' ? 'Blu' : 'Rosso'}`

  return {
    matchId: match.matchId,
    endedAt: match.endedAt,
    tableId: match.tableId,
    redName,
    blueName,
    redScore: match.side === 'RED' ? match.pointsFor : match.pointsAgainst,
    blueScore: match.side === 'BLUE' ? match.pointsFor : match.pointsAgainst,
    durationSeconds: match.durationSeconds,
    resultLabel,
    cancelled: false,
  }
}

function replayHistoryRow(replay: StoredMatchReplay): MatchHistoryRow {
  const { match } = replay
  const red = match.sides.find((side) => side.side === 'RED')
  const blue = match.sides.find((side) => side.side === 'BLUE')
  return {
    matchId: match.matchId,
    endedAt: match.endedAt,
    tableId: match.tableId,
    redName: replaySideName(replay, 'RED'),
    blueName: replaySideName(replay, 'BLUE'),
    redScore: red?.score ?? 0,
    blueScore: blue?.score ?? 0,
    durationSeconds: getReplayMetrics(replay).durationSeconds,
    resultLabel: getResultLabel(replay),
    cancelled: match.reason === 'CANCELLED',
    replay,
  }
}

function participantMatchesForCompletedMatch(match: MatchCompleted): readonly ParticipantHistoryEntry[] {
  if (match.reason === 'CANCELLED') return []

  const red = match.sides.find((side) => side.side === 'RED')
  const blue = match.sides.find((side) => side.side === 'BLUE')
  if (!red || !blue) return []

  const durationSeconds = Math.max(
    0,
    Math.round((Date.parse(match.endedAt) - Date.parse(match.startedAt)) / 1000),
  )
  const entries: ParticipantHistoryEntry[] = []

  for (const [side, opponent] of [[red, blue], [blue, red]] as const) {
    if (!side.participantId) continue
    const matchEntry: ParticipantMatch = {
      matchId: match.matchId,
      venueId: match.venueId,
      tableId: match.tableId,
      gameTypeId: match.gameTypeId,
      ...(match.tournamentMatchId ? { tournamentMatchId: match.tournamentMatchId } : {}),
      endedAt: match.endedAt,
      durationSeconds,
      side: side.side,
      result: side.score === opponent.score
        ? 'DRAW'
        : side.score > opponent.score ? 'WIN' : 'LOSS',
      pointsFor: side.score,
      pointsAgainst: opponent.score,
      ...(opponent.participantId ? { opponentParticipantId: opponent.participantId } : {}),
      ...(opponent.displayName ? { opponentDisplayName: opponent.displayName } : {}),
    }
    entries.push({
      participantId: side.participantId,
      ...(side.displayName ? { participantDisplayName: side.displayName } : {}),
      match: matchEntry,
    })
  }

  return entries
}

function mergeParticipantHistory(
  current: readonly ParticipantHistoryEntry[],
  additions: readonly ParticipantHistoryEntry[],
): readonly ParticipantHistoryEntry[] {
  const entries = new Map<string, ParticipantHistoryEntry>()
  for (const entry of [...additions, ...current]) {
    const key = `${entry.participantId}:${entry.match.matchId}`
    if (!entries.has(key)) entries.set(key, entry)
  }
  const matchIds = [...new Set(
    [...entries.values()]
      .sort((left, right) => Date.parse(right.match.endedAt) - Date.parse(left.match.endedAt))
      .map((entry) => entry.match.matchId),
  )].slice(0, 100)
  const kept = new Set(matchIds)
  return [...entries.values()].filter((entry) => kept.has(entry.match.matchId))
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
  matchEvents,
  storage,
}: {
  stats: StatsRepository
  matchEvents: MatchEventPublisher
  storage: KeyValueStoreUseCases
}) {
  const [searchParams] = useSearchParams()
  const venueId = searchParams.get('venueId') ?? ''
  const networkOnline = useNetworkStatus()
  const queryClient = useQueryClient()
  const [mqttStatus, setMqttStatus] = useState<MqttConnectionStatus>('offline')
  const [realtimeError, setRealtimeError] = useState<string>()
  const [expandedMatchId, setExpandedMatchId] = useState<string>()
  const venueQuery = venueId ? `?venueId=${encodeURIComponent(venueId)}` : ''

  const leaderboard = useQuery({
    queryKey: venueId ? leaderboardQueryKey(venueId) : ['stats', 'leaderboard', 'missing-venue'],
    queryFn: () => stats.getLeaderboard({ venueId, limit: 100 }),
    enabled: Boolean(venueId),
  })
  const summary = useQuery({
    queryKey: venueId ? venueSummaryQueryKey(venueId) : ['stats', 'venue-summary', 'missing-venue'],
    queryFn: async () => (await stats.getVenueSummary(venueId)) ?? null,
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
  const participantHistory = useQuery({
    queryKey: venueId
      ? participantHistoryQueryKey(venueId)
      : ['stats', 'venue-participant-history', 'missing-venue'],
    queryFn: async (): Promise<ParticipantHistorySnapshot> => {
      const key = participantHistoryStorageKey(venueId)
      const cached = await storage.load<ParticipantHistorySnapshot>(key)
      try {
        const participants = await queryClient.ensureQueryData({
          queryKey: leaderboardQueryKey(venueId),
          queryFn: () => stats.getLeaderboard({ venueId, limit: 100 }),
        })
        const entries = await loadVenueMatchHistory(stats, venueId, participants)
        const snapshot: ParticipantHistorySnapshot = {
          entries,
          updatedAt: new Date().toISOString(),
        }
        try {
          await storage.save(key, snapshot)
        } catch (error) {
          return {
            ...snapshot,
            warning: `Storico caricato ma non salvato localmente: ${messageFromError(error)}`,
          }
        }
        return snapshot
      } catch (error) {
        if (cached) {
          return {
            ...cached,
            warning: `Impossibile aggiornare lo storico: ${messageFromError(error)}`,
          }
        }
        throw error
      }
    },
    enabled: Boolean(venueId),
    staleTime: 5 * 60 * 1000,
    refetchInterval: 5 * 60 * 1000,
  })
  const matchDetails = useQuery({
    queryKey: ['stats', 'match-result', expandedMatchId],
    queryFn: async () => expandedMatchId
      ? (await stats.getMatchResult(expandedMatchId)) ?? null
      : null,
    enabled: Boolean(expandedMatchId) &&
      !(history.data ?? EMPTY_REPLAYS).some((replay) =>
        replay.match.matchId === expandedMatchId),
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
        const replay: StoredMatchReplay = {
          match,
          timeline: match.points.map((point) => ({
            seq: point.seq,
            type: 'GoalScored',
            occurredAt: point.occurredAt,
            side: point.side,
          })),
        }
        const current = queryClient.getQueryData<readonly StoredMatchReplay[]>(
          historyQueryKey(venueId),
        ) ?? []
        const next = [
          replay,
          ...current.filter((entry) => entry.match.matchId !== match.matchId),
        ].sort((left, right) =>
          Date.parse(right.match.endedAt) - Date.parse(left.match.endedAt),
        ).slice(0, 100)

        queryClient.setQueryData(historyQueryKey(venueId), next)
        await storage.save(historyStorageKey(venueId), next)

        const participantKey = participantHistoryStorageKey(venueId)
        const cached = await storage.load<ParticipantHistorySnapshot>(participantKey)
        const mergedEntries = mergeParticipantHistory(
          cached?.entries ?? queryClient
            .getQueryData<ParticipantHistorySnapshot>(participantHistoryQueryKey(venueId))
            ?.entries ?? [],
          participantMatchesForCompletedMatch(match),
        )
        const participantSnapshot: ParticipantHistorySnapshot = {
          entries: mergedEntries,
          updatedAt: new Date().toISOString(),
          ...(cached?.warning ? { warning: cached.warning } : {}),
        }
        await storage.save(participantKey, participantSnapshot)
        queryClient.setQueryData(participantHistoryQueryKey(venueId), participantSnapshot)

        await Promise.all([
          queryClient.invalidateQueries({ queryKey: leaderboardQueryPrefix(venueId) }),
          queryClient.invalidateQueries({ queryKey: venueSummaryQueryKey(venueId) }),
        ])
        if (active) setRealtimeError(undefined)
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
  }, [history.isSuccess, matchEvents, networkOnline, queryClient, storage, venueId])

  const replays = history.data ?? EMPTY_REPLAYS
  const participantEntries = participantHistory.data?.entries ?? EMPTY_PARTICIPANT_HISTORY
  const historyRows = useMemo(() => {
    const rows = new Map<string, MatchHistoryRow>()
    for (const entry of getUniqueParticipantMatches(participantEntries)) {
      rows.set(entry.match.matchId, participantHistoryRow(entry))
    }
    for (const replay of replays) {
      rows.set(replay.match.matchId, replayHistoryRow(replay))
    }
    return [...rows.values()].sort((left, right) =>
      Date.parse(right.endedAt) - Date.parse(left.endedAt) ||
      left.matchId.localeCompare(right.matchId),
    )
  }, [participantEntries, replays])
  const localTotals = useMemo(() => {
    const completed = historyRows.filter((row) => !row.cancelled)
    return {
      matches: completed.length,
      totalPoints: completed.reduce((total, row) => total + row.redScore + row.blueScore, 0),
      averageDurationSeconds: completed.length
        ? Math.round(completed.reduce((total, row) => total + row.durationSeconds, 0) / completed.length)
        : 0,
    }
  }, [historyRows])
  const localLeaderboard = useMemo(() => getLocalLeaderboard(replays), [replays])
  const participantLeaderboard = useMemo(
    () => getParticipantHistoryLeaderboard(participantEntries),
    [participantEntries],
  )
  const leaderboardEntries: readonly LeaderboardEntry[] =
    leaderboard.data?.length
      ? leaderboard.data
      : participantLeaderboard.length ? participantLeaderboard : localLeaderboard
  const summaryData: VenueStatsSummary | undefined = summary.data ?? undefined
  const totals = summaryData ?? localTotals
  const isLive = networkOnline && mqttStatus === 'connected'
  const participantHistoryWarning = participantHistory.data?.warning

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
          {(leaderboard.isError || summary.isError || history.isError ||
            participantHistory.isError || participantHistoryWarning || realtimeError) && (
            <p role="alert" className="mb-3 shrink-0 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-2 text-sm text-[var(--cg-color-status-warning)]">
              {realtimeError ?? participantHistoryWarning ??
                'Connessione ai servizi non riuscita: mostro i dati disponibili in cache.'}
            </p>
          )}

          <section aria-label="Riepilogo statistiche" className="mb-4 grid shrink-0 grid-cols-2 gap-3 sm:mb-5 sm:grid-cols-4">
            <StatsTile
              label="Partite concluse"
              value={String(totals.matches)}
              detail={summaryData ? 'Totale del locale' : 'Storico disponibile'}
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
              value={String(historyRows.length)}
              detail="Storico API e replay locali"
            />
          </section>

          <div className="grid min-h-0 flex-1 grid-cols-1 grid-rows-[minmax(0,0.9fr)_minmax(0,1.1fr)] gap-4 lg:grid-cols-[minmax(0,0.85fr)_minmax(0,1.15fr)] lg:grid-rows-1">
            <section aria-labelledby="leaderboard-title" className="flex min-h-0 flex-col overflow-hidden rounded-2xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-secondary-elevated)]">
              <header className="flex shrink-0 items-center justify-between gap-3 border-b border-[var(--cg-color-border-subtle)] px-4 py-3 sm:px-5">
                <div>
                  <h2 id="leaderboard-title" className="text-lg font-bold sm:text-xl">Classifica</h2>
                  <p className="text-xs text-[var(--cg-color-label-secondary)]">
                    {leaderboard.data?.length
                      ? 'Statistiche aggregate del servizio'
                      : participantLeaderboard.length
                        ? 'Calcolata dallo storico dei partecipanti'
                        : 'Calcolata dai replay locali'}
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
                    {historyRows.length > 100
                      ? `Ultime 100 di ${historyRows.length} partite`
                      : `${historyRows.length} partite`}
                  </p>
                </div>
                {(history.isFetching || participantHistory.isFetching) && (
                  <span role="status" className="text-xs text-[var(--cg-color-label-secondary)]">
                    Aggiornamento…
                  </span>
                )}
              </header>
              <div className="min-h-0 flex-1 space-y-3 overflow-auto p-3 sm:p-4">
                {history.isPending || participantHistory.isPending ? (
                  <p role="status" className="p-3 text-sm text-[var(--cg-color-label-secondary)]">
                    Caricamento storico partite…
                  </p>
                ) : historyRows.length === 0 ? (
                  <p className="rounded-xl border border-dashed border-[var(--cg-color-border-subtle)] p-5 text-sm text-[var(--cg-color-label-secondary)]">
                    Nessuna partita trovata per i partecipanti in classifica o ricevuta da questo kiosk.
                  </p>
                ) : historyRows.slice(0, 100).map((row) => {
                  const metrics = row.replay ? getReplayMetrics(row.replay) : undefined
                  const expanded = expandedMatchId === row.matchId
                  const localReplay = expanded ? row.replay : undefined
                  return (
                    <article
                      key={row.matchId}
                      className="rounded-xl border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-primary)] p-3 sm:p-4"
                    >
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <p className="truncate text-xs text-[var(--cg-color-label-tertiary)]">
                            {new Date(row.endedAt).toLocaleString()}
                            {' · Tavolo '}
                            {row.tableId.slice(0, 8)}
                          </p>
                          <h3 className="mt-1 truncate text-sm font-bold sm:text-base">
                            {row.redName} vs {row.blueName}
                          </h3>
                          <p className="text-xs text-[var(--cg-color-label-secondary)]">
                            {row.resultLabel}
                          </p>
                        </div>
                        <Badge tone={row.cancelled ? 'warning' : 'neutral'}>
                          {row.cancelled ? 'Annullata' : 'Conclusa'}
                        </Badge>
                      </div>
                      <div className="mt-3 grid grid-cols-[1fr_auto_1fr] items-center gap-2 text-center">
                        <div className="min-w-0">
                          <p className="truncate text-xs text-[var(--cg-color-label-secondary)]">
                            {row.redName}
                          </p>
                          <p className="text-2xl font-extrabold tabular-nums text-red-400">
                            {row.redScore}
                          </p>
                        </div>
                        <span className="text-sm text-[var(--cg-color-label-tertiary)]">—</span>
                        <div className="min-w-0">
                          <p className="truncate text-xs text-[var(--cg-color-label-secondary)]">
                            {row.blueName}
                          </p>
                          <p className="text-2xl font-extrabold tabular-nums text-blue-400">
                            {row.blueScore}
                          </p>
                        </div>
                      </div>
                      <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 border-t border-[var(--cg-color-border-subtle)] pt-2 text-xs text-[var(--cg-color-label-secondary)]">
                        <span>Durata {formatDuration(row.durationSeconds)}</span>
                        {row.replay && metrics ? (
                          <>
                            <span>Cambi di vantaggio {metrics.leadChanges}</span>
                            <span>
                              Striscia max {metrics.longestStreak
                                ? `${replaySideName(row.replay, metrics.longestStreak.side)} ×${metrics.longestStreak.length}`
                                : '—'}
                            </span>
                          </>
                        ) : (
                          <span>Replay punto per punto disponibile su richiesta</span>
                        )}
                      </div>
                      <button
                        type="button"
                        className="mt-3 text-sm font-semibold text-[var(--cg-color-accent-label)]"
                        aria-expanded={expanded}
                        onClick={() => setExpandedMatchId(expanded ? undefined : row.matchId)}
                      >
                        {expanded ? 'Chiudi replay dettagliato' : 'Apri replay dettagliato'}
                      </button>
                      {expanded && (
                        <div className="mt-3 rounded-lg border border-[var(--cg-color-border-subtle)] p-3 text-sm">
                          {localReplay ? (
                            <>
                              <p className="font-semibold">
                                Durata {formatDuration(metrics?.durationSeconds ?? 0)}
                                {' · Cambi di vantaggio '}
                                {metrics?.leadChanges ?? 0}
                                {' · Striscia massima '}
                                {metrics?.longestStreak
                                  ? `${metrics.longestStreak.side === 'RED' ? row.redName : row.blueName} ×${metrics.longestStreak.length}`
                                  : '—'}
                              </p>
                              {localReplay.match.points.length === 0 ? (
                                <p className="mt-2 text-[var(--cg-color-label-secondary)]">
                                  Nessun punto registrato nel replay.
                                </p>
                              ) : (
                                <ol className="mt-2 max-h-40 space-y-1 overflow-auto">
                                  {localReplay.match.points.map((point) => (
                                    <li key={point.seq} className="flex justify-between gap-3">
                                      <span>
                                        {point.side === 'RED' ? row.redName : row.blueName} segna
                                      </span>
                                      <time dateTime={point.occurredAt} className="shrink-0 text-[var(--cg-color-label-secondary)]">
                                        {new Date(point.occurredAt).toLocaleTimeString()}
                                      </time>
                                    </li>
                                  ))}
                                </ol>
                              )}
                            </>
                          ) : matchDetails.isFetching ? (
                            <p role="status">Caricamento replay dettagliato…</p>
                          ) : matchDetails.isError ? (
                            <p role="alert" className="text-[var(--cg-color-status-warning)]">
                              Replay dettagliato non disponibile: {messageFromError(matchDetails.error)}
                            </p>
                          ) : matchDetails.data ? (
                            <>
                              <p className="font-semibold">
                                Durata {formatDuration(matchDetails.data.durationSeconds)}
                                {' · Cambi di vantaggio '}
                                {matchDetails.data.leadChanges}
                                {' · Striscia massima '}
                                {matchDetails.data.longestStreak
                                  ? `${matchDetails.data.longestStreak.side === 'RED' ? row.redName : row.blueName} ×${matchDetails.data.longestStreak.length}`
                                  : '—'}
                              </p>
                              {matchDetails.data.points.length === 0 ? (
                                <p className="mt-2 text-[var(--cg-color-label-secondary)]">
                                  Nessun punto registrato nel replay.
                                </p>
                              ) : (
                                <ol className="mt-2 max-h-40 space-y-1 overflow-auto">
                                  {matchDetails.data.points.map((point) => (
                                    <li key={point.seq} className="flex justify-between gap-3">
                                      <span>
                                        {point.side === 'RED' ? row.redName : row.blueName} segna
                                      </span>
                                      <time dateTime={point.occurredAt} className="shrink-0 text-[var(--cg-color-label-secondary)]">
                                        {new Date(point.occurredAt).toLocaleTimeString()}
                                      </time>
                                    </li>
                                  ))}
                                </ol>
                              )}
                            </>
                          ) : (
                            <p>Seleziona una partita per caricare il replay.</p>
                          )}
                        </div>
                      )}
                    </article>
                  )
                })}
                <p className="px-2 pb-2 text-xs text-[var(--cg-color-label-tertiary)]">
                  Storico ricostruito dagli incontri dei primi 100 partecipanti in classifica e dagli eventi MQTT ricevuti da questo kiosk. Gli incontri anonimi/non associati a quei partecipanti non sono enumerabili tramite le API disponibili.
                </p>
              </div>
            </section>
          </div>
        </>
      )}
    </main>
  )
}
