import { useEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import type {
  MatchEventEnvelope,
  MatchSide,
  SimulatorTable,
} from '@domain/simulator'
import type { TournamentMatch } from '@domain/tournament/TournamentRepository'
import { Badge, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

const MQTT_STATUS_LABELS = {
  offline: 'Non connesso',
  connecting: 'Connessione…',
  connected: 'Connesso',
  reconnecting: 'Riconnessione…',
  error: 'Errore di connessione',
} as const

export function SimulatorView() {
  const { simulator, tournaments } = useConsoleDependencies()
  const queryClient = useQueryClient()
  const startedTournamentMatches = useRef(new Map<string, TournamentMatch>())
  const [venues, setVenues] = useState<readonly { id: string; name: string; city: string }[]>([])
  const [venueId, setVenueId] = useState('')
  const [tables, setTables] = useState<readonly SimulatorTable[]>([])
  const [venuesLoading, setVenuesLoading] = useState(true)
  const [tablesLoading, setTablesLoading] = useState(false)
  const [redParticipantId, setRedParticipantId] = useState('')
  const [blueParticipantId, setBlueParticipantId] = useState('')
  const [redDisplayName, setRedDisplayName] = useState('')
  const [blueDisplayName, setBlueDisplayName] = useState('')
  const [selectedTournamentId, setSelectedTournamentId] = useState<string | undefined>()
  const [selectedTournamentMatchId, setSelectedTournamentMatchId] = useState('')
  const [publishing, setPublishing] = useState(false)
  const [activeTables, setActiveTables] = useState<ReadonlySet<string>>(new Set())
  const [events, setEvents] = useState<readonly MatchEventEnvelope[]>([])
  const [acks, setAcks] = useState<readonly string[]>([])
  const [mqttStatus, setMqttStatus] = useState<'offline' | 'connecting' | 'connected' | 'reconnecting' | 'error'>('offline')
  const [mqttConnectionRequested, setMqttConnectionRequested] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const tournamentsQuery = useQuery({
    queryKey: ['tournaments', 'in-progress'],
    queryFn: () => tournaments.listTournaments({ status: 'IN_PROGRESS', limit: 100 }),
  })
  const activeTournamentId =
    selectedTournamentId ?? tournamentsQuery.data?.[0]?.id ?? ''
  const activeTournament = tournamentsQuery.data?.find(
    (tournament) => tournament.id === activeTournamentId,
  )
  const tournamentMatchesQuery = useQuery({
    queryKey: ['tournament', activeTournamentId, 'ready-matches', venueId],
    queryFn: () => tournaments.listMatches(activeTournamentId, {
      status: 'READY',
      venueId,
      limit: 500,
    }),
    enabled: Boolean(activeTournamentId && venueId),
  })
  const selectedTournamentMatch = tournamentMatchesQuery.data?.find(
    (match) => match.id === selectedTournamentMatchId,
  )
  if (selectedTournamentMatchId && tournamentMatchesQuery.data && !selectedTournamentMatch) {
    clearTournamentMatch()
  }
  const tableNames = new Map(tables.map((table) => [table.table.id, table.table.name]))

  useEffect(() => simulator.subscribeConnectionState(setMqttStatus), [simulator])

  useEffect(() => {
    let cancelled = false
    void simulator.listVenues()
      .then((loadedVenues) => {
        if (cancelled) return
        setVenues(loadedVenues)
        const loadedVenueId = loadedVenues[0]?.id ?? ''
        setVenueId(loadedVenueId)
        if (loadedVenueId) setTablesLoading(true)
      })
      .catch((reason: unknown) => {
        if (!cancelled) setError(reason instanceof Error ? reason.message : 'Impossibile caricare i locali')
      })
      .finally(() => {
        if (!cancelled) setVenuesLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [simulator])

  useEffect(() => {
    if (!venueId) {
      return
    }
    let cancelled = false
    void simulator.listTables(venueId)
      .then((loadedTables) => {
        if (!cancelled) setTables(loadedTables)
      })
      .catch((reason: unknown) => {
        if (!cancelled) setError(reason instanceof Error ? reason.message : 'Impossibile caricare i tavoli')
      })
      .finally(() => {
        if (!cancelled) setTablesLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [simulator, venueId])

  async function connectMqtt() {
    setError(null)
    setMqttConnectionRequested(true)
    setMqttStatus('connecting')
    try {
      await simulator.connect()
      if (venueId) {
        await simulator.subscribeAcks(venueId, (payload) => {
          setAcks((current) => [JSON.stringify(payload), ...current].slice(0, 8))
        })
      }
      setMqttStatus('connected')
    } catch (reason) {
      setMqttStatus('error')
      setError(reason instanceof Error ? reason.message : 'Connessione MQTT non riuscita')
    }
  }

  async function publish(action: () => Promise<MatchEventEnvelope | readonly MatchEventEnvelope[]>) {
    setError(null)
    setPublishing(true)
    try {
      const result = await action()
      const published = Array.isArray(result) ? result : [result]
      setEvents((current) => [...published.toReversed(), ...current].slice(0, 12))
      if (published.some((event) => event.type === 'MatchEnded')) {
        setActiveTables((current) => {
          const next = new Set(current)
          published.forEach((event) => next.delete(event.tableId))
          return next
        })
      }
      published
        .filter((event) => event.type === 'MatchEnded')
        .forEach((event) => {
          const played = startedTournamentMatches.current.get(event.matchId)
          startedTournamentMatches.current.delete(event.matchId)
          if (!played || event.payload.reason === 'CANCELLED') return
          void queryClient.invalidateQueries({ queryKey: ['tournament', played.tournamentId, 'ready-matches'] })
          if (played.id === selectedTournamentMatchId) clearTournamentMatch()
        })
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Pubblicazione evento non riuscita')
    } finally {
      setPublishing(false)
    }
  }

  function startMatch(table: SimulatorTable) {
    void publish(async () => {
      const event = await simulator.startMatch(table, {
        RED: {
          ...(redParticipantId.trim() ? { participantId: redParticipantId.trim() } : {}),
          ...(redDisplayName.trim() ? { displayName: redDisplayName.trim() } : {}),
        },
        BLUE: {
          ...(blueParticipantId.trim() ? { participantId: blueParticipantId.trim() } : {}),
          ...(blueDisplayName.trim() ? { displayName: blueDisplayName.trim() } : {}),
        },
      }, selectedTournamentMatch ? {
        tournamentMatchId: selectedTournamentMatch.id,
      } : {})
      if (selectedTournamentMatch) startedTournamentMatches.current.set(event.matchId, selectedTournamentMatch)
      setActiveTables((current) => new Set(current).add(table.table.id))
      return event
    })
  }

  function clearTournamentMatch() {
    setSelectedTournamentMatchId('')
    setRedParticipantId('')
    setBlueParticipantId('')
    setRedDisplayName('')
    setBlueDisplayName('')
  }

  function selectTournamentMatch(matchId: string) {
    setSelectedTournamentMatchId(matchId)
    const match = tournamentMatchesQuery.data?.find((item) => item.id === matchId)
    const red = match?.sides.find((side) => side.side === 'RED')
    const blue = match?.sides.find((side) => side.side === 'BLUE')
    setRedParticipantId(red?.participantId ?? '')
    setBlueParticipantId(blue?.participantId ?? '')
    setRedDisplayName(red?.displayName ?? '')
    setBlueDisplayName(blue?.displayName ?? '')
  }

  function scoreGoal(tableId: string, side: MatchSide) {
    void publish(() => simulator.scoreGoal(tableId, side))
  }

  function endMatch(tableId: string) {
    void publish(async () => {
      const event = await simulator.endMatch(tableId, 'CANCELLED')
      setActiveTables((current) => {
        const next = new Set(current)
        next.delete(tableId)
        return next
      })
      return event
    })
  }

  return (
    <AdminSectionShell title="Simulatore" description="Fa finta di essere un hub: serve per provare le partite senza un tavolo vero.">
      <Card elevated className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-lg font-bold">Connessione hub</h2>
            <p className="text-sm text-[var(--cg-color-label-secondary)]">Le conferme arrivano dal locale scelto qui sotto.</p>
          </div>
          <div className="flex items-center gap-2">
            <Badge tone={mqttStatus === 'connected' ? 'success' : mqttStatus === 'error' || mqttStatus === 'reconnecting' ? 'warning' : 'neutral'}>{MQTT_STATUS_LABELS[mqttStatus]}</Badge>
            <button type="button" className="cg-button cg-button-secondary text-sm" onClick={() => void connectMqtt()} disabled={
              mqttStatus === 'connecting' ||
              mqttStatus === 'connected' ||
              mqttStatus === 'reconnecting' ||
              (mqttStatus === 'offline' && mqttConnectionRequested)
            }>
              {mqttStatus === 'connecting' ? 'Connessione…' : mqttStatus === 'connected' ? 'Connesso' : mqttStatus === 'reconnecting' ? 'Riconnessione…' : 'Connetti MQTT'}
            </button>
          </div>
        </div>
        <label className="block text-sm font-semibold">
          Locale
          <select className="mt-2 cg-input block w-full" value={venueId} onChange={(event) => {
            setVenueId(event.target.value)
            setTablesLoading(Boolean(event.target.value))
            if (selectedTournamentMatchId) clearTournamentMatch()
          }} disabled={venuesLoading}>
            {venuesLoading && <option value="">Caricamento locali…</option>}
            {venues.map((venue) => <option key={venue.id} value={venue.id}>{venue.name} · {venue.city}</option>)}
          </select>
        </label>
        <div className="grid gap-3 sm:grid-cols-2">
          <label className="block text-sm font-semibold">
            Torneo in corso (opzionale)
            <select
              className="mt-2 cg-input block w-full"
              value={activeTournamentId}
              onChange={(event) => {
                setSelectedTournamentId(event.target.value)
                clearTournamentMatch()
              }}
              disabled={tournamentsQuery.isPending || !tournamentsQuery.data?.length}
            >
              <option value="">Partita amichevole</option>
              {tournamentsQuery.data?.map((tournament) => (
                <option key={tournament.id} value={tournament.id}>{tournament.name}</option>
              ))}
            </select>
          </label>
          {tournamentsQuery.isError && (
            <p className="mt-1 flex items-center gap-2 text-xs text-[var(--cg-color-status-warning)]">
              <span role="alert">Tornei non disponibili: {tournamentsQuery.error.message}</span>
              <button type="button" className="underline" onClick={() => void tournamentsQuery.refetch()}>
                Riprova
              </button>
            </p>
          )}
          <label className="block text-sm font-semibold">
            Partita pronta
            <select
              className="mt-2 cg-input block w-full"
              value={selectedTournamentMatchId}
              onChange={(event) => selectTournamentMatch(event.target.value)}
              disabled={!activeTournamentId || !venueId || tournamentMatchesQuery.isPending || !tournamentMatchesQuery.data?.length}
            >
              <option value="">
                {!activeTournamentId
                  ? 'Seleziona un torneo'
                  : !venueId
                    ? 'Seleziona un locale'
                    : tournamentMatchesQuery.isPending
                      ? 'Caricamento partite…'
                      : tournamentMatchesQuery.isError
                        ? 'Partite non disponibili'
                        : 'Partita amichevole'}
              </option>
              {tournamentMatchesQuery.data?.map((match) => (
                <option key={match.id} value={match.id}>
                  Turno {match.round} · {match.sides.map((side) => side.displayName ?? side.side).join(' vs ')} · {match.table
                    ? tableNames.get(match.table.tableId) ?? match.table.tableId
                    : 'senza tavolo'}
                </option>
              ))}
            </select>
          </label>
          {tournamentMatchesQuery.isError && activeTournamentId && (
            <p className="mt-1 flex items-center gap-2 text-xs text-[var(--cg-color-status-warning)]">
              <span role="alert">{tournamentMatchesQuery.error.message}</span>
              <button type="button" className="underline" onClick={() => void tournamentMatchesQuery.refetch()}>
                Riprova
              </button>
            </p>
          )}
          {tournamentMatchesQuery.isSuccess && tournamentMatchesQuery.data.length === 0 && (
            <p className="text-xs text-[var(--cg-color-label-secondary)] sm:col-span-2">
              Nessuna partita pronta sui tavoli di questo locale: una partita del torneo va prima messa su un tavolo dalla <Link to="/tournaments" className="underline">pagina dei tornei</Link>.
            </p>
          )}
          {selectedTournamentMatch && !selectedTournamentMatch.table && (
            <p className="text-xs text-[var(--cg-color-status-warning)] sm:col-span-2">
              Questa partita non è su un tavolo: mettila prima su un tavolo dalla <Link to="/tournaments" className="underline">pagina dei tornei</Link>.
            </p>
          )}
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <label className="block text-sm font-semibold">
            ID giocatore, lato rosso (opzionale)
            <input
              className="mt-2 cg-input block w-full"
              value={redParticipantId}
              onChange={(event) => {
                setRedParticipantId(event.target.value)
                setSelectedTournamentMatchId('')
              }}
              placeholder="ID di un giocatore o di un ospite"
            />
          </label>
          <label className="block text-sm font-semibold">
            ID giocatore, lato blu (opzionale)
            <input
              className="mt-2 cg-input block w-full"
              value={blueParticipantId}
              onChange={(event) => {
                setBlueParticipantId(event.target.value)
                setSelectedTournamentMatchId('')
              }}
              placeholder="ID di un giocatore o di un ospite"
            />
          </label>
        </div>
        <p className="text-xs text-[var(--cg-color-label-secondary)]">
          Inserisci l’ID partecipante, non l’ID della sessione. Se lasci vuoto, il match simulato è anonimo.
        </p>
      </Card>

      <Card elevated className="space-y-4">
        <div>
          <h2 className="text-lg font-bold">Tavoli</h2>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">Avvia una partita e segna i gol a mano.</p>
        </div>
        {tablesLoading ? <p className="border-t border-[var(--cg-color-border-subtle)] py-4 text-sm text-[var(--cg-color-label-secondary)]">Caricamento tavoli…</p> : !venueId || tables.length === 0 ? <p className="border-t border-[var(--cg-color-border-subtle)] py-4 text-sm text-[var(--cg-color-label-secondary)]">Nessun tavolo disponibile.</p> : <div className="grid gap-3 sm:grid-cols-2">{tables.map((table) => {
          const active = activeTables.has(table.table.id)
          const tournamentMismatch = Boolean(activeTournament && (
            activeTournament.organizationId !== table.venue.organizationId ||
            activeTournament.gameTypeId !== table.gameType.id ||
            (activeTournament.venueIds.length > 0 && !activeTournament.venueIds.includes(table.venue.id))
          ))
          const otherTable = Boolean(selectedTournamentMatch && (
            selectedTournamentMatch.table?.venueId !== table.venue.id ||
            selectedTournamentMatch.table.tableId !== table.table.id
          ))
          return <div key={table.table.id} className="border-t border-[var(--cg-color-border-subtle)] py-4">
            <div className="flex items-start justify-between gap-3">
              <div><p className="font-semibold">{table.table.name}</p><p className="text-xs text-[var(--cg-color-label-tertiary)]">{table.gameType.name}</p></div>
              <Badge tone={active ? 'success' : 'neutral'}>{active ? 'Partita live' : 'Disponibile'}</Badge>
            </div>
            <div className="mt-3 flex flex-wrap gap-2">
              {!active && <button type="button" className="cg-button cg-button-primary text-sm" onClick={() => startMatch(table)} disabled={publishing || tournamentMismatch || otherTable}>Avvia partita</button>}
              {!active && tournamentMismatch && <p className="w-full text-xs text-[var(--cg-color-status-warning)]">Tavolo non compatibile con il gioco o il locale del torneo.</p>}
              {!active && !tournamentMismatch && otherTable && selectedTournamentMatch?.table && <p className="w-full text-xs text-[var(--cg-color-label-secondary)]">La partita scelta si gioca su {tableNames.get(selectedTournamentMatch.table.tableId) ?? 'un altro tavolo'}.</p>}
              {active && <><button type="button" className="cg-button cg-button-red" onClick={() => scoreGoal(table.table.id, 'RED')} disabled={publishing}>Gol rosso</button><button type="button" className="cg-button cg-button-blue" onClick={() => scoreGoal(table.table.id, 'BLUE')} disabled={publishing}>Gol blu</button><button type="button" className="cg-button cg-button-secondary text-sm" onClick={() => endMatch(table.table.id)} disabled={publishing}>Annulla partita</button></>}
            </div>
          </div>
        })}</div>}
      </Card>

      <div className="grid gap-4 lg:grid-cols-2">
        <Card elevated className="space-y-3">
          <h2 className="text-lg font-bold">Eventi pubblicati</h2>
          {events.length === 0 ? <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun evento pubblicato.</p> : <ul className="space-y-2">{events.map((event) => <li key={event.eventId} className="border-t border-[var(--cg-color-border-subtle)] py-3 text-xs"><code>{event.type} · seq {event.seq}</code><pre className="mt-2 overflow-x-auto">{JSON.stringify(event)}</pre></li>)}</ul>}
        </Card>
        <Card elevated className="space-y-3">
          <h2 className="text-lg font-bold">Ack hub</h2>
          {acks.length === 0 ? <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun ack ricevuto.</p> : <ul className="space-y-2">{acks.map((ack, index) => <li key={`${ack}-${index}`} className="border-t border-[var(--cg-color-border-subtle)] py-3 text-xs"><pre className="overflow-x-auto">{ack}</pre></li>)}</ul>}
        </Card>
      </div>
      {error && <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">{error}</p>}
    </AdminSectionShell>
  )
}
