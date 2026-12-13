import { useEffect, useMemo, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import type { MatchEventPublisher, MqttConnectionStatus } from '@domain/simulator/MatchEvent'
import type {
  Tournament,
  TournamentMatch,
  TournamentRepository,
  TournamentStanding,
} from '@domain/tournament/TournamentRepository'
import { useNetworkStatus } from '@shared/offline/useNetworkStatus'
import './TournamentsStandingsView.css'

type TournamentApi = Pick<
  TournamentRepository,
  'listTournaments' | 'getTournament' | 'getStandings' | 'listMatches'
>
type TournamentEvents = Pick<
  MatchEventPublisher,
  'connect' | 'subscribeMatchCompleted' | 'subscribeConnectionState'
>

interface TournamentSnapshot {
  readonly tournament: Tournament
  readonly standings: readonly TournamentStanding[]
  readonly matches: readonly TournamentMatch[]
}

interface TournamentCache {
  readonly version: 1
  readonly tournaments: readonly Tournament[]
  readonly snapshots: Readonly<Record<string, TournamentSnapshot>>
  readonly selectedTournamentId?: string
}

const EMPTY_CACHE: TournamentCache = {
  version: 1,
  tournaments: [],
  snapshots: {},
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isTournament(value: unknown): value is Tournament {
  return isRecord(value) &&
    typeof value.id === 'string' &&
    typeof value.name === 'string' &&
    typeof value.status === 'string' &&
    typeof value.organizationId === 'string'
}

function isStanding(value: unknown): value is TournamentStanding {
  return isRecord(value) &&
    typeof value.rank === 'number' &&
    typeof value.participantId === 'string' &&
    typeof value.displayName === 'string' &&
    typeof value.played === 'number' &&
    typeof value.wins === 'number' &&
    typeof value.draws === 'number' &&
    typeof value.losses === 'number' &&
    typeof value.points === 'number' &&
    typeof value.scoreFor === 'number' &&
    typeof value.scoreAgainst === 'number'
}

function isTournamentMatch(value: unknown): value is TournamentMatch {
  return isRecord(value) &&
    typeof value.id === 'string' &&
    typeof value.tournamentId === 'string' &&
    typeof value.round === 'number' &&
    typeof value.slot === 'number' &&
    typeof value.status === 'string' &&
    Array.isArray(value.sides)
}

function isSnapshot(value: unknown): value is TournamentSnapshot {
  return isRecord(value) &&
    isTournament(value.tournament) &&
    Array.isArray(value.standings) &&
    value.standings.every(isStanding) &&
    Array.isArray(value.matches) &&
    value.matches.every(isTournamentMatch)
}

function isTournamentCache(value: unknown): value is TournamentCache {
  return isRecord(value) &&
    value.version === 1 &&
    Array.isArray(value.tournaments) &&
    value.tournaments.every(isTournament) &&
    isRecord(value.snapshots) &&
    Object.values(value.snapshots).every(isSnapshot) &&
    (value.selectedTournamentId === undefined ||
      typeof value.selectedTournamentId === 'string')
}

function cacheKey(venueId: string): string {
  return `connected-games:kiosk-tournaments:v1:${venueId}`
}

function readCache(venueId: string): { cache: TournamentCache; unavailable: boolean } {
  if (!venueId || typeof window === 'undefined') {
    return { cache: EMPTY_CACHE, unavailable: false }
  }
  try {
    const stored = window.localStorage.getItem(cacheKey(venueId))
    if (!stored) return { cache: EMPTY_CACHE, unavailable: false }
    const parsed: unknown = JSON.parse(stored)
    return isTournamentCache(parsed)
      ? { cache: parsed, unavailable: false }
      : { cache: EMPTY_CACHE, unavailable: true }
  } catch {
    return { cache: EMPTY_CACHE, unavailable: true }
  }
}

function updateCache(
  venueId: string,
  update: (cache: TournamentCache) => TournamentCache,
): boolean {
  if (!venueId || typeof window === 'undefined') return true
  try {
    const stored = window.localStorage.getItem(cacheKey(venueId))
    const parsed: unknown = stored ? JSON.parse(stored) : undefined
    const current = isTournamentCache(parsed) ? parsed : EMPTY_CACHE
    window.localStorage.setItem(cacheKey(venueId), JSON.stringify(update(current)))
    return true
  } catch {
    return false
  }
}

function visibleTournaments(tournaments: readonly Tournament[]): readonly Tournament[] {
  return tournaments.filter((tournament) =>
    tournament.status !== 'DRAFT' && tournament.status !== 'CANCELLED',
  )
}

function chooseTournament(tournaments: readonly Tournament[]): string | undefined {
  return tournaments.find((tournament) => tournament.status === 'IN_PROGRESS')?.id ??
    tournaments.find((tournament) => tournament.status === 'REGISTRATION_OPEN')?.id ??
    tournaments[0]?.id
}

function tournamentStatusLabel(status: Tournament['status']): string {
  switch (status) {
    case 'REGISTRATION_OPEN': return 'Iscrizioni aperte'
    case 'IN_PROGRESS': return 'In corso'
    case 'COMPLETED': return 'Concluso'
    case 'DRAFT': return 'Bozza'
    case 'CANCELLED': return 'Annullato'
  }
}

function matchSideName(match: TournamentMatch, side: 'RED' | 'BLUE'): string {
  const participant = match.sides.find((entry) => entry.side === side)
  return participant?.displayName ?? (participant?.participantId
    ? `Partecipante ${participant.participantId.slice(0, 8)}`
    : 'In attesa')
}

export function TournamentsStandingsView({
  tournaments,
  matchEvents,
}: {
  tournaments: TournamentApi
  matchEvents: TournamentEvents
}) {
  const [searchParams] = useSearchParams()
  const venueId = searchParams.get('venueId') ?? ''
  const queryClient = useQueryClient()
  const networkOnline = useNetworkStatus()
  const [selectedId, setSelectedId] = useState<string>()
  const [mqttStatus, setMqttStatus] = useState<MqttConnectionStatus>('offline')
  const [cacheWriteFailed, setCacheWriteFailed] = useState(false)
  const cacheRead = useMemo(() => readCache(venueId), [venueId])
  const cache = cacheRead.cache
  const queryKey = useMemo(() => ['kiosk-tournaments', venueId] as const, [venueId])

  const tournamentListQuery = useQuery({
    queryKey: [...queryKey, 'list'],
    queryFn: async () => {
      const result = await tournaments.listTournaments({ venueId, limit: 100 })
      const visible = visibleTournaments(result)
      const saved = updateCache(venueId, (current) => ({ ...current, tournaments: visible }))
      setCacheWriteFailed(!saved)
      return visible
    },
    enabled: Boolean(venueId),
    initialData: cache.tournaments.length > 0 ? cache.tournaments : undefined,
  })

  const tournamentOptions = visibleTournaments(tournamentListQuery.data ?? [])
  const cachedSelection = cache.selectedTournamentId &&
    tournamentOptions.some((tournament) => tournament.id === cache.selectedTournamentId)
    ? cache.selectedTournamentId
    : undefined
  const selectedTournamentId = selectedId &&
    tournamentOptions.some((tournament) => tournament.id === selectedId)
    ? selectedId
    : cachedSelection ?? chooseTournament(tournamentOptions)

  const snapshotQuery = useQuery({
    queryKey: [...queryKey, 'snapshot', selectedTournamentId],
    queryFn: async (): Promise<TournamentSnapshot> => {
      if (!selectedTournamentId) throw new Error('No tournament is selected')
      const [tournament, standings, matches] = await Promise.all([
        tournaments.getTournament(selectedTournamentId),
        tournaments.getStandings(selectedTournamentId),
        tournaments.listMatches(selectedTournamentId, { limit: 100 }),
      ])
      if (!tournament) throw new Error('The selected tournament was not found')
      const snapshot = { tournament, standings, matches }
      const saved = updateCache(venueId, (current) => ({
        ...current,
        snapshots: { ...current.snapshots, [selectedTournamentId]: snapshot },
      }))
      setCacheWriteFailed(!saved)
      return snapshot
    },
    enabled: Boolean(selectedTournamentId),
    initialData: selectedTournamentId
      ? cache.snapshots[selectedTournamentId]
      : undefined,
  })

  useEffect(() => {
    let cancelled = false
    let unsubscribeMatch: (() => Promise<void>) | undefined
    const unsubscribeState = matchEvents.subscribeConnectionState((status) => {
      setMqttStatus(status)
    })

    async function connectToTournamentEvents() {
      try {
        await matchEvents.connect()
        if (cancelled) return
        setMqttStatus('connected')
        unsubscribeMatch = await matchEvents.subscribeMatchCompleted((match) => {
          if (match.venueId !== venueId) return
          void queryClient.invalidateQueries({ queryKey })
        })
        if (cancelled) await unsubscribeMatch()
      } catch {
        if (!cancelled) {
          setMqttStatus('error')
        }
      }
    }

    void connectToTournamentEvents()
    return () => {
      cancelled = true
      unsubscribeState()
      if (unsubscribeMatch) {
        void unsubscribeMatch().catch((error: unknown) => {
          console.warn('Unable to unsubscribe from tournament match updates', error)
        })
      }
    }
  }, [matchEvents, queryClient, queryKey, venueId])

  const snapshot = snapshotQuery.data
  const isOffline = !networkOnline ||
    mqttStatus !== 'connected' ||
    tournamentListQuery.isError ||
    snapshotQuery.isError
  const cacheUnavailable = cacheRead.unavailable || cacheWriteFailed

  return (
    <section className="cg-tournaments-view" aria-label="Tornei e classifiche">
      <header className="flex flex-wrap items-end justify-between gap-5">
        <div>
          <p className="text-sm font-bold uppercase tracking-[0.18em] text-[var(--cg-color-accent-label)]">
            Arena · Torneo
          </p>
          <h2 className="mt-2 text-3xl font-extrabold tracking-tight sm:text-5xl">
            Tornei e classifiche
          </h2>
        </div>
        <div className="flex flex-wrap items-center gap-4">
          <label className="grid gap-2 text-sm font-semibold" htmlFor="kiosk-tournament-select">
            Seleziona torneo
            <select
              id="kiosk-tournament-select"
              className="cg-input min-w-64 text-base"
              value={selectedTournamentId ?? ''}
              onChange={(event) => {
                const nextId = event.target.value || undefined
                setSelectedId(nextId)
                const saved = updateCache(venueId, (current) => ({
                  ...current,
                  selectedTournamentId: nextId,
                }))
                setCacheWriteFailed(!saved)
              }}
              disabled={tournamentOptions.length === 0}
            >
              {tournamentOptions.map((tournament) => (
                <option key={tournament.id} value={tournament.id}>
                  {tournament.name} · {tournamentStatusLabel(tournament.status)}
                </option>
              ))}
            </select>
          </label>
          <span
            className={`cg-kiosk-network-indicator${isOffline ? ' is-offline' : ''}`}
            role="status"
            aria-live="polite"
          >
            <span className="cg-status-dot" />
            {isOffline
              ? snapshot || tournamentListQuery.data
                ? 'Offline · dati salvati'
                : 'Offline · dati non disponibili'
              : 'Online · aggiornato'}
          </span>
        </div>
      </header>

      {cacheUnavailable && (
        <p className="text-sm text-[var(--cg-color-status-warning)]" role="status">
          La cache locale non è disponibile; i dati mostrati dipendono dalla connessione.
        </p>
      )}

      {!venueId ? (
        <p className="mt-8 rounded-xl border border-[var(--cg-color-border-subtle)] p-6 text-lg text-[var(--cg-color-label-secondary)]">
          Seleziona il locale aggiungendo <code>?venueId=…</code> all’URL.
        </p>
      ) : tournamentListQuery.isPending ? (
        <p className="mt-8 text-lg text-[var(--cg-color-label-secondary)]" role="status">
          Caricamento tornei…
        </p>
      ) : tournamentListQuery.isError && !tournamentListQuery.data ? (
        <p className="mt-8 text-lg text-[var(--cg-color-status-warning)]" role="alert">
          Impossibile caricare i tornei e non è disponibile una copia locale.
        </p>
      ) : tournamentOptions.length === 0 ? (
        <p className="mt-8 rounded-xl border border-[var(--cg-color-border-subtle)] p-6 text-lg text-[var(--cg-color-label-secondary)]">
          Nessun torneo attivo o concluso per questo locale.
        </p>
      ) : snapshotQuery.isError && !snapshot ? (
        <p className="mt-8 text-lg text-[var(--cg-color-status-warning)]" role="alert">
          Impossibile caricare classifica e incontri del torneo selezionato.
        </p>
      ) : snapshot ? (
        <div className="cg-tournaments-board">
          <section className="cg-tournament-panel min-h-0" aria-labelledby="standings-title">
            <div className="mb-5 flex flex-wrap items-baseline justify-between gap-3">
              <div>
                <h3 id="standings-title" className="text-2xl font-bold sm:text-3xl">
                  {snapshot.tournament.name}
                </h3>
                <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                  {tournamentStatusLabel(snapshot.tournament.status)}
                  {snapshot.tournament.currentRound
                    ? ` · Turno ${snapshot.tournament.currentRound}`
                    : ''}
                </p>
              </div>
              <span className="text-sm text-[var(--cg-color-label-secondary)]">
                Classifica ufficiale
              </span>
            </div>
            {snapshot.standings.length === 0 ? (
              <p className="rounded-lg border border-[var(--cg-color-border-subtle)] p-5 text-[var(--cg-color-label-secondary)]">
                La classifica sarà disponibile all’inizio del torneo.
              </p>
            ) : (
              <div className="cg-tournament-table-wrap">
                <table className="w-full border-collapse text-left">
                  <thead>
                    <tr className="border-b border-[var(--cg-color-border-default)] text-xs uppercase tracking-wider text-[var(--cg-color-label-secondary)] sm:text-sm">
                      <th className="px-3 py-3">Pos.</th>
                      <th className="px-3 py-3">Partecipante</th>
                      <th className="px-3 py-3 text-right">G</th>
                      <th className="px-3 py-3 text-right">V / P</th>
                      <th className="px-3 py-3 text-right">Pt</th>
                      <th className="px-3 py-3 text-right">Diff.</th>
                    </tr>
                  </thead>
                  <tbody>
                    {snapshot.standings.map((standing) => (
                      <tr
                        key={standing.participantId}
                        className="border-b border-[var(--cg-color-border-subtle)] text-base sm:text-lg"
                      >
                        <td className="px-3 py-4 font-bold text-[var(--cg-color-accent-label)]">
                          {standing.rank}
                        </td>
                        <th scope="row" className="px-3 py-4 font-semibold">
                          {standing.displayName}
                        </th>
                        <td className="px-3 py-4 text-right tabular-nums">{standing.played}</td>
                        <td className="px-3 py-4 text-right tabular-nums">
                          {standing.wins} / {standing.losses}
                          {standing.draws > 0 ? ` / ${standing.draws} N` : ''}
                        </td>
                        <td className="px-3 py-4 text-right font-bold tabular-nums">
                          {standing.points}
                        </td>
                        <td className="px-3 py-4 text-right tabular-nums">
                          {standing.scoreFor - standing.scoreAgainst > 0 ? '+' : ''}
                          {standing.scoreFor - standing.scoreAgainst}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          <section className="cg-tournament-panel min-h-0" aria-labelledby="matches-title">
            <div className="mb-5 flex items-baseline justify-between gap-3">
              <div>
                <h3 id="matches-title" className="text-xl font-bold sm:text-2xl">
                  Turni e incontri
                </h3>
                <p className="mt-1 text-sm text-[var(--cg-color-label-secondary)]">
                  Prossime partite e risultati del tabellone
                </p>
              </div>
              <span className="text-sm font-semibold text-[var(--cg-color-label-secondary)]">
                {snapshot.matches.length} incontri
              </span>
            </div>
            {snapshot.matches.length === 0 ? (
              <p className="rounded-lg border border-[var(--cg-color-border-subtle)] p-5 text-[var(--cg-color-label-secondary)]">
                Gli incontri compariranno quando il torneo sarà iniziato.
              </p>
            ) : (
              <div className="cg-tournament-rounds">
                {Array.from(new Set(snapshot.matches.map((match) => match.round))).map((round) => (
                  <section key={round} aria-label={`Turno ${round}`}>
                    <h4 className="mb-3 text-sm font-bold uppercase tracking-wider text-[var(--cg-color-accent-label)]">
                      Turno {round}
                    </h4>
                    <ul className="grid gap-3">
                      {snapshot.matches
                        .filter((match) => match.round === round)
                        .map((match) => (
                          <li
                            key={match.id}
                            className="rounded-lg border border-[var(--cg-color-border-subtle)] bg-[var(--cg-color-bg-secondary-elevated)] p-4"
                          >
                            <div className="flex items-center justify-between gap-4">
                              <span className="min-w-0 truncate font-semibold">
                                {matchSideName(match, 'RED')}
                                <span className="px-2 text-[var(--cg-color-label-tertiary)]">vs</span>
                                {matchSideName(match, 'BLUE')}
                              </span>
                              {match.result ? (
                                <strong className="shrink-0 text-lg tabular-nums">
                                  {match.result.redScore} – {match.result.blueScore}
                                </strong>
                              ) : (
                                <span className="shrink-0 text-sm text-[var(--cg-color-label-secondary)]">
                                  {match.status === 'READY' ? 'Pronto' : 'In attesa'}
                                </span>
                              )}
                            </div>
                          </li>
                        ))}
                    </ul>
                  </section>
                ))}
              </div>
            )}
          </section>
        </div>
      ) : null}
    </section>
  )
}
