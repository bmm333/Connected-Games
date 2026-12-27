import type { GameType } from './TableLookup'

/** What the pages need to know about a game to talk about its matches. */
export interface GameRules {
  /** One point decides the match, as in chess: there is a winner or a draw, and no score to follow. */
  readonly resultOnly: boolean
  /** What a point is called. */
  readonly point: { readonly one: string; readonly many: string }
}

const GOAL = { one: 'gol', many: 'gol' } as const
const POINT = { one: 'punto', many: 'punti' } as const
const GAMES_WITH_GOALS = /calc|biliardino|foosball|football|soccer/i

/**
 * The catalog does not say what a point is called, so the name of the game decides. A game that is not known
 * (yet) has goals: this is what the hub calls the points of every match.
 */
export function gameRules(game: Partial<Pick<GameType, 'name' | 'pointsToWin'>> = {}): GameRules {
  return {
    resultOnly: game.pointsToWin === 1,
    point: game.name === undefined || GAMES_WITH_GOALS.test(game.name) ? GOAL : POINT,
  }
}

/** The result of a match on one line. A game with only a winner says when nobody won. */
export function resultText(red: number, blue: number, rules: GameRules, separator = '–'): string {
  return rules.resultOnly && red === blue ? 'Patta' : `${red}${separator}${blue}`
}
