import type { TableLobby } from '@domain/simulator'

const SIDES = [
  { side: 'RED', label: 'Rosso', color: 'text-[var(--cg-color-team-red)]' },
  { side: 'BLUE', label: 'Blu', color: 'text-[var(--cg-color-team-blue)]' },
] as const

/** Who sits on the two sides for the next match. */
export function TableSeats({ seats }: { seats: TableLobby['seats'] }) {
  return (
    <ul aria-label="Posti della prossima partita" className="space-y-1">
      {SIDES.map(({ side, label, color }) => {
        const name = seats.find((seat) => seat.side === side)?.displayName
        return (
          <li key={side} className="flex gap-2">
            <strong className={`w-14 shrink-0 ${color}`}>{label}</strong>
            <span className={`min-w-0 break-words ${name ? '' : 'text-[var(--cg-color-label-secondary)]'}`}>
              {name ?? 'Libero'}
            </span>
          </li>
        )
      })}
    </ul>
  )
}
