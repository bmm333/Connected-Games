import { gameRules } from '@domain/catalog/gameRules'
import type { GameType } from '@domain/catalog/TableLookup'
import type { MatchSide } from '@domain/simulator'

/** What the buttons that give a point to a side say: in a game with only a winner, a point ends the match. */
export function pointButtonLabel(game: Pick<GameType, 'name' | 'pointsToWin'>, side: MatchSide): string {
  const { resultOnly, point } = gameRules(game)
  const colour = side === 'RED' ? 'rosso' : 'blu'
  if (resultOnly) return `Vince ${colour}`
  return `${point.one === 'gol' ? 'Gol' : 'Punto'} ${colour}`
}
