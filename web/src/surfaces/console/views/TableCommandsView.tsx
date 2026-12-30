import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import type {
  Match,
  MatchStreamStatus,
  SimulatorTable,
  TableCommand,
} from '@domain/simulator'
import { TableQrCode } from '@surfaces/shared/TableQrCode'
import { TableSeats } from '@surfaces/shared/TableSeats'
import { useTableLobby } from '@surfaces/shared/useTableLobby'
import { Badge, Card } from '@ui'
import type { ConsoleDependencies } from '../composition-root'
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
        <div className="grid gap-3 gap-x-8 lg:grid-cols-2">
          {tablesQuery.data.map((table) => (
            <TableCommandCard
              key={table.table.id}
              table={table}
              venue={venueCommands}
            />
          ))}
        </div>
      )}
    </AdminSectionShell>
  )
}

function TableCommandCard({
  table,
  venue: { commands, status, lobbies, playerUrl },
}: {
  table: SimulatorTable
  venue: NonNullable<ConsoleDependencies['venueCommands']>
}) {
  const { hubOnline, lobby } = useTableLobby(lobbies, table.table.id) ?? { hubOnline: false }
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
          {connection !== 'connected' ? 'Hub non raggiungibile' : live ? 'In corso' : 'Libero'}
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
            <button type="button" className="cg-button cg-button-red" disabled={disabled} onClick={() => void send(() => commands.scoreGoal(table, 'RED'))}>Gol rosso</button>
            <button type="button" className="cg-button cg-button-blue" disabled={disabled} onClick={() => void send(() => commands.scoreGoal(table, 'BLUE'))}>Gol blu</button>
            <button type="button" className="cg-button cg-button-secondary text-sm" disabled={disabled} onClick={() => void send(() => commands.cancelMatch(table))}>Annulla partita</button>
          </>
        ) : (
          <button type="button" className="cg-button cg-button-primary text-sm" disabled={disabled} onClick={() => void send(() => commands.startMatch(table))}>Avvia partita</button>
        )}
      </div>
      {lobby && (
        <section className="flex flex-wrap items-center gap-4" aria-label="Prossima partita">
          {playerUrl && (
            <TableQrCode table={table.table} playerUrl={playerUrl} joinCode={lobby.joinCode} />
          )}
          <div className="min-w-0 space-y-3">
            <TableSeats seats={lobby.seats} />
            <button type="button" className="cg-button cg-button-secondary text-sm" disabled={disabled || lobby.seats.length === 0} onClick={() => void send(() => commands.clearSeats(table))}>Libera i posti</button>
          </div>
        </section>
      )}
      {connection === 'connected' && !hubOnline && (
        <p role="status" className="text-sm text-[var(--cg-color-status-warning)]">L’hub del locale non risponde: i giocatori non possono prendere posto.</p>
      )}
      {error && <p role="alert" className="text-xs text-[var(--cg-color-status-warning)]">{error}</p>}
    </Card>
  )
}
