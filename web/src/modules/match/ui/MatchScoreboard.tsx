import { gameRules } from '@domain/catalog/gameRules'
import type { Match, MatchSide } from '@domain/simulator'

const SIDES = [
  { side: 'RED', tone: 'is-red', fallback: 'Rosso', testId: 'home-points' },
  { side: 'BLUE', tone: 'is-blue', fallback: 'Blu', testId: 'away-points' },
] as const

type ScoreboardMatch = Pick<Match, 'sides' | 'winnerSide'> & Partial<Pick<Match, 'pointsToWin' | 'status'>>

/** How the match went for one side, for a game that has no score. */
function outcome({ status, winnerSide }: ScoreboardMatch, side: MatchSide): string {
  if (status === 'IN_PROGRESS') return 'In gioco'
  if (status === 'CANCELLED') return 'Annullata'
  if (!winnerSide) return 'Patta'
  return winnerSide === side ? 'Vince' : 'Perde'
}

/**
 * The score as the two halves of the table, one for each team. A game with only a winner, as chess, has no
 * score and no red and blue sides: it shows how it went for each player.
 */
export function MatchScoreboard({
  match,
  compact = false,
  className = '',
}: {
  match: ScoreboardMatch
  compact?: boolean
  className?: string
}) {
  const { resultOnly } = gameRules(match)
  return (
    <div className={`cg-scoreboard${resultOnly ? ' is-result' : ''}${compact ? ' is-compact' : ''} ${className}`.trim()}>
      {SIDES.map(({ side, tone, fallback, testId }) => {
        const team = match.sides.find((item) => item.side === side)
        const score = team?.score ?? 0
        return (
          <div key={side} className={`cg-scoreboard-side ${tone}`}>
            <p className="cg-scoreboard-name">{team?.displayName ?? (resultOnly ? 'Giocatore' : fallback)}</p>
            {/* The key restarts the animation at every goal. */}
            <strong key={score} data-testid={testId} className="cg-scoreboard-score">
              {resultOnly ? outcome(match, side) : score}
            </strong>
            {/* The line is there on both sides, so that the two scores stay level. */}
            {match.winnerSide && !resultOnly && (
              <p className="cg-scoreboard-winner">{match.winnerSide === (side satisfies MatchSide) ? 'Vince' : '\u00a0'}</p>
            )}
          </div>
        )
      })}
    </div>
  )
}
