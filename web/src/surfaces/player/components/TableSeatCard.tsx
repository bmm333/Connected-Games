import { useCallback, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import type { Session } from '@domain/auth/Session'
import type { Table } from '@domain/catalog/TableLookup'
import { SeatHttpError, type MatchSide, type SeatRefusal } from '@domain/simulator'
import { isSessionEndedError } from '@shared/communication/sessionEnded'
import { Button, Card, Input } from '@ui'
import { useTableSeat } from '../hooks/useTableSeat'

const SIDE_LABELS: Record<MatchSide, string> = { RED: 'rosso', BLUE: 'blu' }

const REFUSALS: Record<SeatRefusal, string> = {
  BAD_CODE: 'Il codice del QR è scaduto: cambia ogni minuto. Inquadra di nuovo il QR.',
  SIDE_TAKEN: 'Questo lato è già occupato. Prova con l’altro.',
  ALREADY_SEATED: 'Hai già un posto a questo tavolo.',
  NOT_SEATED: 'Non hai un posto a questo tavolo.',
  UNKNOWN_TABLE: 'Il locale non riconosce questo tavolo. Chiedi al personale.',
  NO_ANSWER: 'Il tavolo non ha ancora risposto. Aspetta un momento o riprova.',
}

function failureMessage(error: Error): string {
  const status = error instanceof SeatHttpError ? error.status : undefined
  if (status === 401 || isSessionEndedError(error)) return 'La sessione è scaduta. Scegli un nome e riprova.'
  if (status === 403) return 'Questa sessione non è di un giocatore. Esci e rientra come ospite.'
  if (status === 429) return 'Troppe richieste. Aspetta un momento e riprova.'
  if (status === 503) return 'Il tavolo non è collegato in questo momento. Riprova tra poco.'
  return 'Richiesta non riuscita. Controlla la connessione e riprova.'
}

function Problem({ children }: { children: string }) {
  return <p role="alert" className="text-[var(--cg-color-status-warning)]">{children}</p>
}

/** The seat of the player in the next match of the table (ADR026). */
export function TableSeatCard({ table, joinCode }: { table: Table; joinCode?: string }) {
  const navigate = useNavigate()
  const openMatch = useCallback(
    () => void navigate(`/match/${table.id}`, { state: { tableName: table.name } }),
    [navigate, table.id, table.name],
  )
  const { session, seat, take, leave } = useTableSeat(table, joinCode, openMatch)

  if (session.isPending) return null

  if (seat.phase === 'seated' || seat.phase === 'leaving') {
    // ALREADY_SEATED is what the card says anyway.
    const refusal = seat.refusal === 'ALREADY_SEATED' ? undefined : seat.refusal
    const problem = leave.error ? failureMessage(leave.error) : refusal && REFUSALS[refusal]
    return (
      <Card elevated className="space-y-4">
        <div role="status" className="space-y-2">
          <h2 className="text-lg font-bold">
            {seat.side ? `Il tuo posto: lato ${SIDE_LABELS[seat.side]}` : 'Hai già un posto a questo tavolo'}
          </h2>
          <p className="text-[var(--cg-color-label-secondary)]">
            La partita la avvia il personale. Quando inizia, la vedi qui.
          </p>
        </div>
        {problem && <Problem>{problem}</Problem>}
        <Button
          type="button"
          variant="secondary"
          className="w-full"
          disabled={leave.isPending || seat.phase === 'leaving'}
          onClick={() => leave.mutate()}
        >
          {leave.isPending || seat.phase === 'leaving' ? 'Lascio il posto…' : 'Lascia il posto'}
        </Button>
      </Card>
    )
  }

  if (joinCode === undefined || seat.refusal === 'BAD_CODE') {
    return (
      <Card elevated className="space-y-4">
        <h2 className="text-lg font-bold">Vuoi giocare?</h2>
        {seat.refusal === 'BAD_CODE'
          ? <Problem>{REFUSALS.BAD_CODE}</Problem>
          : <p>Inquadra il QR sullo schermo del tavolo per prendere posto.</p>}
        <Link className="cg-button cg-button-secondary w-full" to="/scan-table">Inquadra il QR</Link>
      </Card>
    )
  }

  const problem = take.error ? failureMessage(take.error) : seat.refusal && REFUSALS[seat.refusal]
  return (
    <SeatForm
      // A session that starts or ends changes the rules of the name.
      key={session.data?.id ?? 'visitor'}
      session={session.data ?? undefined}
      busy={take.isPending || seat.phase === 'joining'}
      problem={take.isPending ? undefined : problem}
      onTake={(side, displayName) => take.mutate({ side, displayName, code: joinCode })}
    />
  )
}

interface SeatFormProps {
  session?: Session
  busy: boolean
  problem?: string
  onTake: (side: MatchSide, displayName: string) => void
}

function SeatForm({ session, busy, problem, onTake }: SeatFormProps) {
  // The name of a visitor is also the nickname of its guest session, which identity wants of 2 to 24 characters.
  const [min, max] = session ? [1, 40] : [2, 24]
  const [name, setName] = useState((session?.displayName ?? '').slice(0, max))
  const displayName = name.trim()
  const disabled = busy || displayName.length < min

  return (
    <Card elevated className="space-y-4">
      <h2 className="text-lg font-bold">Prendi posto</h2>
      <Input
        label="Nome in partita"
        value={name}
        onChange={(event) => setName(event.target.value)}
        maxLength={max}
        autoComplete="nickname"
        disabled={busy}
      />
      {problem && <Problem>{problem}</Problem>}
      <div role="group" aria-label="Scegli il lato" className="grid grid-cols-2 gap-3">
        <Button type="button" variant="red" disabled={disabled} onClick={() => onTake('RED', displayName)}>
          Lato rosso
        </Button>
        <Button type="button" variant="blue" disabled={disabled} onClick={() => onTake('BLUE', displayName)}>
          Lato blu
        </Button>
      </div>
      {busy && <p role="status">Chiedo il posto al tavolo…</p>}
    </Card>
  )
}
