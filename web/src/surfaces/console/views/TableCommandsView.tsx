import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import type {
  Match,
  MatchSseClient,
  MatchStreamStatus,
  SimulatorTable,
  TableCommand,
} from '@domain/simulator'
import type {
  Tournament,
  TournamentMatch,
  TournamentRepository,
} from '@domain/tournament/TournamentRepository'
import type { TableCommandUseCase } from '@use-cases/simulator/TableCommandUseCase'
import { Badge, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

interface ReadyMatch {
  readonly tournament: Tournament
  readonly match: TournamentMatch
}

async function listReadyMatches(tournaments: TournamentRepository, venueId: string): Promise<readonly ReadyMatch[]> {
  const inProgress = await tournaments.listTournaments({ status: 'IN_PROGRESS', venueId, limit: 100 })
  const matches = await Promise.all(inProgress.map(async (tournament) => {
    const ready = await tournaments.listMatches(tournament.id, { status: 'READY', venueId, limit: 500 })
    return ready.map((match) => ({ tournament, match }))
  }))
  return matches.flat()
}

export function TableCommandsView() {
  const { simulator, tournaments, venueCommands } = useConsoleDependencies()
  const tablesQuery = useQuery({
    queryKey: ['console', 'venue-command-tables', venueCommands?.venueId],
    queryFn: () => simulator.listTables(venueCommands?.venueId ?? ''),
    enabled: venueCommands !== undefined,
  })
  const readyMatchesQuery = useQuery({
    queryKey: ['tournaments', 'ready-matches', venueCommands?.venueId],
    queryFn: () => listReadyMatches(tournaments, venueCommands?.venueId ?? ''),
    enabled: venueCommands !== undefined,
    refetchInterval: 30_000,
  })

  return (
    <AdminSectionShell
      title="Comandi tavolo"
      description="Avvia una partita, segna un gol o annulla. Il tabellone si aggiorna da solo."
    >
      {!venueCommands ? (
        <Card elevated>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            Broker del locale non configurato: controlla il file config.json di questa console.
          </p>
        </Card>
      ) : tablesQuery.isPending ? (
        <p role="status" className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento tavoli…</p>
      ) : tablesQuery.isError ? (
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare i tavoli del locale.</p>
      ) : tablesQuery.data.length === 0 ? (
        <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun tavolo in questo locale.</p>
      ) : (
        <>
          {readyMatchesQuery.isError && (
            <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">
              Partite dei tornei non disponibili: si possono avviare solo partite amichevoli.
            </p>
          )}
          <div className="grid gap-3 gap-x-8 lg:grid-cols-2">
            {tablesQuery.data.map((table) => (
              <TableCommandCard
                key={table.table.id}
                table={table}
                readyMatches={readyMatchesQuery.data?.filter((item) => item.match.table?.tableId === table.table.id) ?? []}
                commands={venueCommands.commands}
                status={venueCommands.status}
              />
            ))}
          </div>
        </>
      )}
    </AdminSectionShell>
  )
}

function TableCommandCard({
  table,
  readyMatches,
  commands,
  status,
}: {
  table: SimulatorTable
  readyMatches: readonly ReadyMatch[]
  commands: TableCommandUseCase
  status: MatchSseClient
}) {
  const [match, setMatch] = useState<Match>()
  const [connection, setConnection] = useState<MatchStreamStatus>('connecting')
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string>()
  const [tournamentMatchId, setTournamentMatchId] = useState('')

  useEffect(
    () => status.subscribe(table.table.id, setMatch, setConnection),
    [status, table.table.id],
  )

  async function send(command: () => Promise<TableCommand>) {
    setError(undefined)
    setSending(true)
    try {
      await command()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Invio del comando non riuscito')
    } finally {
      setSending(false)
    }
  }

  const live = match?.status === 'IN_PROGRESS'
  const disabled = sending || connection !== 'connected'
  const playable = readyMatches.filter((item) =>
    !(match?.status === 'COMPLETED' && match.tournamentMatchId === item.match.id))
  const chosen = playable.find((item) => item.match.id === tournamentMatchId)
  const score = (side: 'RED' | 'BLUE') => match?.sides.find((item) => item.side === side)?.score ?? 0

  return (
    <Card elevated className="space-y-3">
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="font-semibold">{table.table.name}</p>
          <p className="text-xs text-[var(--cg-color-label-tertiary)]">{table.gameType.name}</p>
        </div>
        <Badge tone={connection !== 'connected' ? 'warning' : live ? 'success' : 'neutral'}>
          {connection !== 'connected' ? 'Hub non raggiungibile' : live ? 'In corso' : 'Libero'}
        </Badge>
      </div>
      {match && (
        <p className="text-2xl font-bold" aria-label="Punteggio">
          {score('RED')} – {score('BLUE')}
          {!live && <span className="ml-2 text-sm font-normal text-[var(--cg-color-label-secondary)]">ultima partita</span>}
        </p>
      )}
      {!live && playable.length > 0 && (
        <label className="block text-sm font-semibold">
          Partita del torneo
          <select
            className="mt-2 cg-input block w-full"
            value={chosen ? tournamentMatchId : ''}
            onChange={(event) => setTournamentMatchId(event.target.value)}
            disabled={disabled}
          >
            <option value="">Partita amichevole</option>
            {playable.map((item) => (
              <option key={item.match.id} value={item.match.id}>
                {item.tournament.name} · Turno {item.match.round} · {item.match.sides.map((side) => side.displayName ?? side.side).join(' vs ')}
              </option>
            ))}
          </select>
        </label>
      )}
      <div className="flex flex-wrap gap-2">
        {live ? (
          <>
            <button type="button" className="cg-button cg-button-red" disabled={disabled} onClick={() => void send(() => commands.scoreGoal(table, 'RED'))}>Gol rosso</button>
            <button type="button" className="cg-button cg-button-blue" disabled={disabled} onClick={() => void send(() => commands.scoreGoal(table, 'BLUE'))}>Gol blu</button>
            <button type="button" className="cg-button cg-button-secondary text-sm" disabled={disabled} onClick={() => void send(() => commands.cancelMatch(table))}>Annulla partita</button>
          </>
        ) : (
          <button type="button" className="cg-button cg-button-primary text-sm" disabled={disabled} onClick={() => void send(async () => {
            const command = await commands.startMatch(table, chosen?.match)
            setTournamentMatchId('')
            return command
          })}>Avvia partita</button>
        )}
      </div>
      {error && <p role="alert" className="text-xs text-[var(--cg-color-status-warning)]">{error}</p>}
    </Card>
  )
}
