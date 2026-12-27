import { gameRules, type GameRules } from '@domain/catalog/gameRules'
import type { Match, MatchGoal } from '@domain/simulator'

function timeOfDay(iso: string): string {
  return new Date(iso).toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' })
}

/** Time of play when something happened, as minutes and seconds from the start. */
function matchClock(startedAt: string, occurredAt: string): string {
  const seconds = Math.max(0, Math.round((Date.parse(occurredAt) - Date.parse(startedAt)) / 1000))
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

interface MatchEventFeedProps {
  /** What a point is called in this game. */
  point?: GameRules['point']
  match: Pick<Match, 'startedAt' | 'endedAt' | 'status'> & {
    readonly sides: readonly { readonly side: 'RED' | 'BLUE'; readonly displayName?: string }[]
  }
  goals: readonly MatchGoal[]
  /** Goals of the score whose author and time are not known. */
  missing?: number
  /** Shows only the last goals, without the start and the end of the match. */
  limit?: number
}

/**
 * The goals as in a match report, the last one first: the score in the middle, and who scored and when on the
 * side of the team, red on the left and blue on the right as on the scoreboard.
 */
export function MatchEventFeed({
  match,
  goals,
  missing = 0,
  limit,
  point = gameRules().point,
}: MatchEventFeedProps) {
  const nameOf = (side: MatchGoal['side']) =>
    match.sides.find((item) => item.side === side)?.displayName ?? (side === 'RED' ? 'Rosso' : 'Blu')
  const shown = [...goals].reverse().slice(0, limit)

  return (
    <ol className="cg-goals" aria-label="Cronaca della partita">
      {limit === undefined && match.endedAt && (
        <li className="cg-goals-note">
          {match.status === 'CANCELLED' ? 'Partita annullata' : 'Partita conclusa'} alle{' '}
          <time dateTime={match.endedAt}>{timeOfDay(match.endedAt)}</time>
        </li>
      )}
      {shown.map((goal) => (
        <li key={goal.red + goal.blue} className={`cg-goal ${goal.side === 'RED' ? 'is-red' : 'is-blue'}`}>
          <span className="cg-goal-text">
            <strong>{`${point.one === 'gol' ? 'Gol' : 'Punto'} di ${nameOf(goal.side)}`}</strong>
            <span className="cg-goal-time">
              {matchClock(match.startedAt, goal.occurredAt)}, ore{' '}
              <time dateTime={goal.occurredAt}>{timeOfDay(goal.occurredAt)}</time>
            </span>
          </span>
          <span className="cg-goal-score">{`${goal.red}–${goal.blue}`}</span>
        </li>
      ))}
      {missing > 0 && (
        <li className="cg-goals-note">
          {`Di ${missing} ${missing === 1 ? point.one : point.many} non abbiamo il dettaglio.`}
        </li>
      )}
      {limit === undefined && (
        <li className="cg-goals-note">
          Inizio alle <time dateTime={match.startedAt}>{timeOfDay(match.startedAt)}</time>
        </li>
      )}
    </ol>
  )
}
