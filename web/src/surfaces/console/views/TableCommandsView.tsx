import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import type {
  Match,
  MatchSseClient,
  MatchStreamStatus,
  SimulatorTable,
  TableCommand,
} from '@domain/simulator'
import type { TableCommandUseCase } from '@use-cases/simulator/TableCommandUseCase'
import { Badge, Card } from '@ui'
import { useConsoleDependencies } from '../dependencies'
import { AdminSectionShell } from './AdminSectionShell'

export function TableCommandsView() {
  const { simulator, venueCommands } = useConsoleDependencies()
  const tablesQuery = useQuery({
    queryKey: ['console', 'venue-command-tables', venueCommands?.venueId],
    queryFn: () => simulator.listTables(venueCommands?.venueId ?? ''),
    enabled: venueCommands !== undefined,
  })

  return (
    <AdminSectionShell
      title="Comandi tavolo"
      description="Invia i comandi ai tavoli tramite il broker del locale: l’hub gestisce la partita e aggiorna i tabelloni."
    >
      {!venueCommands ? (
        <Card elevated>
          <p className="text-sm text-[var(--cg-color-label-secondary)]">
            Broker del locale non configurato: imposta VITE_VENUE_ID e VITE_VENUE_MQTT_URL.
          </p>
        </Card>
      ) : tablesQuery.isPending ? (
        <p role="status" className="text-sm text-[var(--cg-color-label-secondary)]">Caricamento tavoli…</p>
      ) : tablesQuery.isError ? (
        <p role="alert" className="text-sm text-[var(--cg-color-status-warning)]">Impossibile caricare i tavoli del locale.</p>
      ) : tablesQuery.data.length === 0 ? (
        <p className="text-sm text-[var(--cg-color-label-secondary)]">Nessun tavolo in questo locale.</p>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          {tablesQuery.data.map((table) => (
            <TableCommandCard
              key={table.table.id}
              table={table}
              commands={venueCommands.commands}
              status={venueCommands.status}
            />
          ))}
        </div>
      )}
    </AdminSectionShell>
  )
}

function TableCommandCard({
  table,
  commands,
  status,
}: {
  table: SimulatorTable
  commands: TableCommandUseCase
  status: MatchSseClient
}) {
  const [match, setMatch] = useState<Match>()
  const [connection, setConnection] = useState<MatchStreamStatus>('connecting')
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string>()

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
  const score = (side: 'RED' | 'BLUE') => match?.sides.find((item) => item.side === side)?.score ?? 0

  return (
    <Card elevated className="space-y-3">
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="font-semibold">{table.table.name}</p>
          <p className="text-xs text-[var(--cg-color-label-tertiary)]">{table.gameType.name}</p>
        </div>
        <Badge tone={connection !== 'connected' ? 'warning' : live ? 'success' : 'neutral'}>
          {connection !== 'connected' ? 'Hub non raggiungibile' : live ? 'Partita live' : 'Libero'}
        </Badge>
      </div>
      {match && (
        <p className="text-2xl font-bold" aria-label="Punteggio">
          {score('RED')} – {score('BLUE')}
          {!live && <span className="ml-2 text-sm font-normal text-[var(--cg-color-label-secondary)]">ultima partita</span>}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        {live ? (
          <>
            <button type="button" className="cg-button cg-button-secondary text-sm" disabled={disabled} onClick={() => void send(() => commands.scoreGoal(table, 'RED'))}>Gol rosso</button>
            <button type="button" className="cg-button cg-button-secondary text-sm" disabled={disabled} onClick={() => void send(() => commands.scoreGoal(table, 'BLUE'))}>Gol blu</button>
            <button type="button" className="cg-button cg-button-secondary text-sm" disabled={disabled} onClick={() => void send(() => commands.cancelMatch(table))}>Annulla partita</button>
          </>
        ) : (
          <button type="button" className="cg-button cg-button-primary text-sm" disabled={disabled} onClick={() => void send(() => commands.startMatch(table))}>Avvia partita</button>
        )}
      </div>
      {error && <p role="alert" className="text-xs text-[var(--cg-color-status-warning)]">{error}</p>}
    </Card>
  )
}
