import { describe, expect, it } from 'vitest'
import { gameRules, resultText } from './gameRules'

describe('rules of a game', () => {
  it('has goals in foosball and points in the other games', () => {
    expect(gameRules({ name: 'Calciobalilla', pointsToWin: 10 }))
      .toEqual({ resultOnly: false, point: { one: 'gol', many: 'gol' } })
    expect(gameRules({ name: 'Freccette', pointsToWin: 501 }))
      .toEqual({ resultOnly: false, point: { one: 'punto', many: 'punti' } })
  })

  it('has only a winner or a draw when one point decides the match', () => {
    const chess = gameRules({ name: 'Scacchi', pointsToWin: 1 })

    expect(chess.resultOnly).toBe(true)
    expect(resultText(1, 0, chess)).toBe('1–0')
    expect(resultText(0, 0, chess)).toBe('Patta')
  })

  it('shows the score of a draw in a game with points', () => {
    expect(resultText(5, 5, gameRules({ name: 'Calciobalilla', pointsToWin: 10 }), ' – ')).toBe('5 – 5')
  })

  it('talks about goals while the game is not known', () => {
    expect(gameRules()).toEqual({ resultOnly: false, point: { one: 'gol', many: 'gol' } })
  })
})
