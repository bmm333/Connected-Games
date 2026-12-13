import { describe, expect, it, vi } from 'vitest'
import type { StatsRepository } from '@domain/stats/StatsRepository'
import { loadVenueMatchHistory } from './LoadVenueMatchHistory'

const venueId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'

function participantMatch(index: number) {
  return {
    matchId: `match-${index}`,
    venueId,
    tableId: venueId,
    gameTypeId: venueId,
    endedAt: new Date(Date.UTC(2026, 0, 1, 0, 0, index)).toISOString(),
    durationSeconds: 300,
    side: 'RED' as const,
    result: 'WIN' as const,
    pointsFor: 5,
    pointsAgainst: 3,
  }
}

describe('loadVenueMatchHistory', () => {
  it('paginates participant history and carries display names into cached entries', async () => {
    const firstPage = Array.from({ length: 100 }, (_, index) => participantMatch(index))
    const lastMatch = participantMatch(100)
    const stats: Pick<StatsRepository, 'getLeaderboard' | 'getParticipantMatches'> = {
      getLeaderboard: vi.fn(async () => [{
        rank: 1,
        participantId: 'player-1',
        displayName: 'Player One',
        matches: 101,
        wins: 101,
        losses: 0,
        draws: 0,
        pointsFor: 505,
        pointsAgainst: 303,
      }]),
      getParticipantMatches: vi.fn(async (_participantId, params) =>
        params?.offset === 100 ? [lastMatch] : firstPage,
      ),
    }

    const history = await loadVenueMatchHistory(stats, venueId)

    expect(history).toHaveLength(101)
    expect(history[0]).toMatchObject({
      participantId: 'player-1',
      participantDisplayName: 'Player One',
      match: lastMatch,
    })
    expect(stats.getLeaderboard).toHaveBeenCalledWith({ venueId, limit: 100 })
    expect(stats.getParticipantMatches).toHaveBeenNthCalledWith(1, 'player-1', {
      venueId,
      limit: 100,
      offset: 0,
    })
    expect(stats.getParticipantMatches).toHaveBeenNthCalledWith(2, 'player-1', {
      venueId,
      limit: 100,
      offset: 100,
    })
  })

  it('does not request participant pages when the venue has no ranked participants', async () => {
    const stats: Pick<StatsRepository, 'getLeaderboard' | 'getParticipantMatches'> = {
      getLeaderboard: vi.fn(async () => []),
      getParticipantMatches: vi.fn(),
    }

    await expect(loadVenueMatchHistory(stats, venueId)).resolves.toEqual([])
    expect(stats.getParticipantMatches).not.toHaveBeenCalled()
  })
})
