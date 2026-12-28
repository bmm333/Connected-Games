import type { Match, MatchSide } from '@domain/simulator'

const SIDES = [
  { side: 'RED', tone: 'is-red', fallback: 'Rosso', testId: 'home-points' },
  { side: 'BLUE', tone: 'is-blue', fallback: 'Blu', testId: 'away-points' },
] as const

/** The score as the two halves of the table, one for each team. */
export function MatchScoreboard({
  match,
  compact = false,
  className = '',
}: {
  match: Pick<Match, 'sides' | 'winnerSide'>
  compact?: boolean
  className?: string
}) {
  return (
    <div className={`cg-scoreboard${compact ? ' is-compact' : ''} ${className}`.trim()}>
      {SIDES.map(({ side, tone, fallback, testId }) => {
        const team = match.sides.find((item) => item.side === side)
        const score = team?.score ?? 0
        return (
          <div key={side} className={`cg-scoreboard-side ${tone}`}>
            <p className="cg-scoreboard-name">{team?.displayName ?? fallback}</p>
            {/* The key restarts the animation at every goal. */}
            <strong key={score} data-testid={testId} className="cg-scoreboard-score">
              {score}
            </strong>
            {/* The line is there on both sides, so that the two scores stay level. */}
            {match.winnerSide && (
              <p className="cg-scoreboard-winner">{match.winnerSide === (side satisfies MatchSide) ? 'Vince' : '\u00a0'}</p>
            )}
          </div>
        )
      })}
    </div>
  )
}
