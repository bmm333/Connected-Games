import { describe, expect, it } from 'vitest'
import type { Match, MatchTimelineEntry } from './MatchEvent'
import { matchGoals, observeGoals } from './MatchGoals'

function match(red: number, blue: number, id = 'match-1'): Match {
  return {
    id,
    tableId: 'table-1',
    venueId: 'venue-1',
    gameTypeId: 'game-1',
    status: 'IN_PROGRESS',
    mode: 'INDIVIDUAL',
    pointsToWin: 10,
    sides: [{ side: 'RED', score: red }, { side: 'BLUE', score: blue }],
    startedAt: '2026-12-01T20:00:00.000Z',
  }
}

const goal = (seq: number, side: 'RED' | 'BLUE'): MatchTimelineEntry =>
  ({ seq, type: 'GoalScored', side, occurredAt: `2026-12-01T20:0${seq}:00.000Z` })

describe('matchGoals', () => {
  it('gives every goal of the timeline its side and the score after it', () => {
    const { goals, missing } = matchGoals(match(2, 1), [
      goal(4, 'RED'),
      { seq: 1, type: 'MatchStarted', occurredAt: '2026-12-01T20:00:00.000Z' },
      goal(2, 'RED'),
      goal(3, 'BLUE'),
    ], undefined)

    expect(goals.map(({ side, red, blue }) => [side, red, blue])).toEqual([
      ['RED', 1, 0], ['BLUE', 1, 1], ['RED', 2, 1],
    ])
    expect(missing).toBe(0)
  })

  it('adds a goal seen live that the timeline does not have yet, without repeating the others', () => {
    let observed = observeGoals(undefined, match(1, 0), 'start')
    observed = observeGoals(observed, match(1, 1), 'seen-1')
    observed = observeGoals(observed, match(2, 1), 'seen-2')

    const { goals } = matchGoals(match(2, 1), [goal(2, 'RED'), goal(3, 'BLUE')], observed)

    expect(goals.map(({ side, occurredAt }) => [side, occurredAt])).toEqual([
      ['RED', '2026-12-01T20:02:00.000Z'], ['BLUE', '2026-12-01T20:03:00.000Z'], ['RED', 'seen-2'],
    ])
  })

  it('counts the goals it knows nothing about instead of inventing them', () => {
    const joined = observeGoals(undefined, match(3, 2), 'start')
    const jumped = observeGoals(joined, match(5, 2), 'after a reconnection')

    expect(jumped.goals).toEqual([])
    expect(matchGoals(match(5, 2), undefined, jumped)).toEqual({ goals: [], missing: 7 })
  })

  it('starts again with the next match of the table', () => {
    const first = observeGoals(observeGoals(undefined, match(0, 0), 'a'), match(1, 0), 'b')
    const second = observeGoals(first, match(0, 0, 'match-2'), 'c')

    expect(first.goals).toHaveLength(1)
    expect(second.goals).toEqual([])
    expect(matchGoals(match(0, 0, 'match-2'), undefined, first).goals).toEqual([])
  })
})
