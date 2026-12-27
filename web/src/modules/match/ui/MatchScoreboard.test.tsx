import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { Match } from '@domain/simulator'
import { MatchEventFeed } from './MatchEventFeed'
import { MatchScoreboard } from './MatchScoreboard'

const match: Match = {
  id: 'match-1',
  tableId: 'table-1',
  venueId: 'venue-1',
  gameTypeId: 'game-1',
  status: 'COMPLETED',
  mode: 'INDIVIDUAL',
  pointsToWin: 1,
  sides: [
    { side: 'RED', displayName: 'Anna', score: 1 },
    { side: 'BLUE', displayName: 'Bruno', score: 0 },
  ],
  winnerSide: 'RED',
  startedAt: '2026-12-01T10:00:00.000Z',
}

describe('MatchScoreboard', () => {
  it('shows who won, not a score, when one point decides the match', () => {
    render(<MatchScoreboard match={match} />)

    expect(screen.getByText('Vince')).toBeInTheDocument()
    expect(screen.getByText('Perde')).toBeInTheDocument()
    expect(screen.queryByText('1')).not.toBeInTheDocument()
  })

  it('says that a match without a winner is a draw', () => {
    render(<MatchScoreboard match={{ ...match, winnerSide: undefined }} />)

    expect(screen.getAllByText('Patta')).toHaveLength(2)
  })

  it('keeps the score in the other games', () => {
    render(<MatchScoreboard match={{ ...match, pointsToWin: 10 }} />)

    expect(screen.getByText('1')).toBeInTheDocument()
    expect(screen.queryByText('Perde')).not.toBeInTheDocument()
  })
})

describe('MatchEventFeed', () => {
  it('calls a point with the word of the game', () => {
    const goals = [{ side: 'RED' as const, occurredAt: match.startedAt, red: 1, blue: 0 }]
    const { rerender } = render(<MatchEventFeed match={match} goals={goals} />)
    expect(screen.getByText('Gol di Anna')).toBeInTheDocument()

    rerender(<MatchEventFeed match={match} goals={goals} point={{ one: 'punto', many: 'punti' }} />)
    expect(screen.getByText('Punto di Anna')).toBeInTheDocument()
  })
})
