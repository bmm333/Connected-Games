import { describe, expect, it } from 'vitest'
import type { MatchCompleted } from '@domain/simulator'
import {
  getLocalLeaderboard,
  getLocalVenueTotals,
  getParticipantHistoryLeaderboard,
  getParticipantHistoryTotals,
  getReplayMetrics,
  getUniqueParticipantMatches,
  type StoredMatchReplay,
} from './LocalMatchHistory'

const uuid = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'

function completedMatch(overrides: Partial<MatchCompleted> = {}): MatchCompleted {
  return {
    eventId: uuid,
    tenantId: 'venue-org',
    venueId: uuid,
    tableId: uuid,
    matchId: uuid,
    gameTypeId: uuid,
    mode: 'INDIVIDUAL',
    pointsToWin: 5,
    startedAt: '2026-12-01T10:00:00.000Z',
    endedAt: '2026-12-01T10:05:00.000Z',
    reason: 'SCORE_REACHED',
    points: [],
    sides: [
      { side: 'RED', participantId: 'player-red', displayName: 'Rosso', score: 3 },
      { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu', score: 2 },
    ],
    ...overrides,
  }
}

describe('LocalMatchHistory', () => {
  it('derives replay metrics from MatchCompleted points when no REST timeline is stored', () => {
    const replay: StoredMatchReplay = {
      match: completedMatch({
        points: [
          { seq: 1, side: 'BLUE', occurredAt: '2026-12-01T10:01:00Z' },
          { seq: 2, side: 'RED', occurredAt: '2026-12-01T10:02:00Z' },
          { seq: 3, side: 'RED', occurredAt: '2026-12-01T10:03:00Z' },
        ],
      }),
    }

    expect(getReplayMetrics(replay)).toEqual({
      durationSeconds: 300,
      leadChanges: 1,
      longestStreak: { side: 'RED', length: 2 },
    })
  })

  it('derives replay duration, lead changes, and longest scoring streak', () => {
    const replay: StoredMatchReplay = {
      match: completedMatch(),
      timeline: [
        { seq: 1, type: 'GoalScored', occurredAt: '2026-12-01T10:01:00Z', side: 'RED' },
        { seq: 2, type: 'GoalScored', occurredAt: '2026-12-01T10:02:00Z', side: 'BLUE' },
        { seq: 3, type: 'GoalScored', occurredAt: '2026-12-01T10:03:00Z', side: 'BLUE' },
        { seq: 4, type: 'GoalScored', occurredAt: '2026-12-01T10:04:00Z', side: 'RED' },
        { seq: 5, type: 'MatchEnded', occurredAt: '2026-12-01T10:05:00Z' },
      ],
    }

    expect(getReplayMetrics(replay)).toEqual({
      durationSeconds: 300,
      leadChanges: 1,
      longestStreak: { side: 'BLUE', length: 2 },
    })
  })

  it('derives venue totals and a ranked participant table while excluding cancelled matches', () => {
    const replays: StoredMatchReplay[] = [
      { match: completedMatch() },
      {
        match: completedMatch({
          matchId: `${uuid}-cancelled`,
          reason: 'CANCELLED',
          sides: [
            { side: 'RED', participantId: 'player-red', score: 9 },
            { side: 'BLUE', participantId: 'player-blue', score: 0 },
          ],
        }),
      },
    ]

    expect(getLocalVenueTotals(replays)).toEqual({
      matches: 1,
      totalPoints: 5,
      averageDurationSeconds: 300,
    })
    expect(getLocalLeaderboard(replays)).toEqual([
      {
        rank: 1,
        participantId: 'player-red',
        displayName: 'Rosso',
        matches: 1,
        wins: 1,
        losses: 0,
        draws: 0,
        pointsFor: 3,
        pointsAgainst: 2,
      },
      {
        rank: 2,
        participantId: 'player-blue',
        displayName: 'Blu',
        matches: 1,
        wins: 0,
        losses: 1,
        draws: 0,
        pointsFor: 2,
        pointsAgainst: 3,
      },
    ])
  })

  it('deduplicates matches discovered from both participants and aggregates their match histories', () => {
    const match = {
      matchId: uuid,
      venueId: uuid,
      tableId: uuid,
      gameTypeId: uuid,
      endedAt: '2026-12-01T10:05:00.000Z',
      durationSeconds: 300,
      side: 'RED' as const,
      result: 'WIN' as const,
      pointsFor: 3,
      pointsAgainst: 2,
      opponentParticipantId: 'player-blue',
      opponentDisplayName: 'Blu',
    }
    const history = [
      { participantId: 'player-red', participantDisplayName: 'Rosso', match },
      {
        participantId: 'player-blue',
        participantDisplayName: 'Blu',
        match: { ...match, side: 'BLUE' as const, result: 'LOSS' as const, pointsFor: 2, pointsAgainst: 3 },
      },
    ]

    expect(getUniqueParticipantMatches(history)).toHaveLength(1)
    expect(getParticipantHistoryTotals(history)).toEqual({
      matches: 1,
      totalPoints: 5,
      averageDurationSeconds: 300,
    })
    expect(getParticipantHistoryLeaderboard(history).map((entry) => [
      entry.participantId,
      entry.wins,
      entry.losses,
    ])).toEqual([
      ['player-red', 1, 0],
      ['player-blue', 0, 1],
    ])
  })
})
