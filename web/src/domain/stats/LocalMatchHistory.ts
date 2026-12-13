import type { MatchCompleted, MatchTimelineEntry } from '@domain/simulator'
import type {
  LeaderboardEntry,
  MatchResult,
  ParticipantMatch,
} from './StatsRepository'

export interface StoredMatchReplay {
  readonly match: MatchCompleted
  readonly timeline?: readonly MatchTimelineEntry[]
}

export interface ReplayMetrics {
  readonly durationSeconds: number
  readonly leadChanges: number
  readonly longestStreak?: {
    readonly side: 'RED' | 'BLUE'
    readonly length: number
  }
}

export interface LocalVenueTotals {
  readonly matches: number
  readonly totalPoints: number
  readonly averageDurationSeconds: number
}

export interface ParticipantHistoryEntry {
  readonly participantId: string
  readonly participantDisplayName?: string
  readonly match: ParticipantMatch
}

export function getReplayMetrics(replay: StoredMatchReplay): ReplayMetrics {
  const { match } = replay
  const timeline = replay.timeline ?? match.points.map((point) => ({
    seq: point.seq,
    type: 'GoalScored' as const,
    occurredAt: point.occurredAt,
    side: point.side,
  }))
  return {
    durationSeconds: Math.max(
      0,
      Math.round((Date.parse(match.endedAt) - Date.parse(match.startedAt)) / 1000),
    ),
    ...getScoringMetrics(timeline),
  }
}

export function getMatchResultReplayMetrics(result: MatchResult): ReplayMetrics {
  return {
    durationSeconds: result.durationSeconds,
    ...getScoringMetrics(result.points.map((point) => ({
      seq: point.seq,
      type: 'GoalScored',
      occurredAt: point.occurredAt,
      side: point.side,
    }))),
  }
}

function getScoringMetrics(
  timeline: readonly MatchTimelineEntry[],
): Pick<ReplayMetrics, 'leadChanges' | 'longestStreak'> {
  let redScore = 0
  let blueScore = 0
  let previousLeader: 'RED' | 'BLUE' | undefined
  let leadChanges = 0
  let streakSide: 'RED' | 'BLUE' | undefined
  let streakLength = 0
  let longestStreak: ReplayMetrics['longestStreak']

  for (const entry of timeline) {
    if (entry.type !== 'GoalScored' || !entry.side) continue

    if (entry.side === 'RED') redScore += 1
    else blueScore += 1

    if (streakSide === entry.side) streakLength += 1
    else {
      streakSide = entry.side
      streakLength = 1
    }
    if (!longestStreak || streakLength > longestStreak.length) {
      longestStreak = { side: entry.side, length: streakLength }
    }

    const currentLeader = redScore === blueScore
      ? undefined
      : redScore > blueScore ? 'RED' : 'BLUE'
    if (currentLeader) {
      if (previousLeader && currentLeader !== previousLeader) leadChanges += 1
      previousLeader = currentLeader
    }
  }

  return {
    leadChanges,
    ...(longestStreak ? { longestStreak } : {}),
  }
}

export function getLocalVenueTotals(
  replays: readonly StoredMatchReplay[],
): LocalVenueTotals {
  const completed = replays.filter(({ match }) => match.reason !== 'CANCELLED')
  const durations = completed.map((replay) => getReplayMetrics(replay).durationSeconds)

  return {
    matches: completed.length,
    totalPoints: completed.reduce(
      (total, { match }) => total + match.sides.reduce((points, side) => points + side.score, 0),
      0,
    ),
    averageDurationSeconds: durations.length
      ? Math.round(durations.reduce((total, duration) => total + duration, 0) / durations.length)
      : 0,
  }
}

export function getLocalLeaderboard(
  replays: readonly StoredMatchReplay[],
): readonly LeaderboardEntry[] {
  const participants = new Map<string, {
    displayName?: string
    matches: number
    wins: number
    losses: number
    draws: number
    pointsFor: number
    pointsAgainst: number
  }>()

  for (const { match } of replays) {
    if (match.reason === 'CANCELLED') continue
    const red = match.sides.find((side) => side.side === 'RED')
    const blue = match.sides.find((side) => side.side === 'BLUE')
    if (!red || !blue) continue

    for (const [side, opponent] of [[red, blue], [blue, red]] as const) {
      if (!side.participantId) continue
      const current = participants.get(side.participantId) ?? {
        matches: 0,
        wins: 0,
        losses: 0,
        draws: 0,
        pointsFor: 0,
        pointsAgainst: 0,
      }
      current.displayName = side.displayName ?? current.displayName
      current.matches += 1
      current.pointsFor += side.score
      current.pointsAgainst += opponent.score
      if (side.score === opponent.score) current.draws += 1
      else if (side.score > opponent.score) current.wins += 1
      else current.losses += 1
      participants.set(side.participantId, current)
    }
  }

  const ranked = [...participants.entries()]
    .map(([participantId, totals]) => ({ participantId, ...totals }))
    .sort((left, right) =>
      right.wins - left.wins ||
      (right.pointsFor - right.pointsAgainst) - (left.pointsFor - left.pointsAgainst) ||
      left.participantId.localeCompare(right.participantId),
    )

  let rank = 0
  return ranked.map((entry, index) => {
    const difference = entry.pointsFor - entry.pointsAgainst
    const previous = ranked[index - 1]
    if (!previous ||
      previous.wins !== entry.wins ||
      previous.pointsFor - previous.pointsAgainst !== difference) {
      rank = index + 1
    }
    return { ...entry, rank }
  })
}

export function getUniqueParticipantMatches(
  entries: readonly ParticipantHistoryEntry[],
): readonly ParticipantHistoryEntry[] {
  const matches = new Map<string, ParticipantHistoryEntry>()
  for (const entry of entries) {
    const current = matches.get(entry.match.matchId)
    if (!current || (
      !current.match.opponentDisplayName && entry.match.opponentDisplayName
    )) {
      matches.set(entry.match.matchId, entry)
    }
  }
  return [...matches.values()].sort((left, right) =>
    Date.parse(right.match.endedAt) - Date.parse(left.match.endedAt),
  )
}

export function getParticipantHistoryTotals(
  entries: readonly ParticipantHistoryEntry[],
): LocalVenueTotals {
  const matches = getUniqueParticipantMatches(entries)
  return {
    matches: matches.length,
    totalPoints: matches.reduce(
      (total, { match }) => total + match.pointsFor + match.pointsAgainst,
      0,
    ),
    averageDurationSeconds: matches.length
      ? Math.round(matches.reduce(
        (total, { match }) => total + match.durationSeconds,
        0,
      ) / matches.length)
      : 0,
  }
}

export function getParticipantHistoryLeaderboard(
  entries: readonly ParticipantHistoryEntry[],
): readonly LeaderboardEntry[] {
  const participantMatches = new Set<string>()
  const participants = new Map<string, {
    displayName?: string
    matches: number
    wins: number
    losses: number
    draws: number
    pointsFor: number
    pointsAgainst: number
  }>()

  for (const entry of entries) {
    const key = `${entry.participantId}:${entry.match.matchId}`
    if (participantMatches.has(key)) continue
    participantMatches.add(key)

    const current = participants.get(entry.participantId) ?? {
      matches: 0,
      wins: 0,
      losses: 0,
      draws: 0,
      pointsFor: 0,
      pointsAgainst: 0,
    }
    current.displayName = entry.participantDisplayName ?? current.displayName
    current.matches += 1
    current.pointsFor += entry.match.pointsFor
    current.pointsAgainst += entry.match.pointsAgainst
    if (entry.match.result === 'WIN') current.wins += 1
    else if (entry.match.result === 'LOSS') current.losses += 1
    else current.draws += 1
    participants.set(entry.participantId, current)
  }

  const ranked = [...participants.entries()]
    .map(([participantId, totals]) => ({ participantId, ...totals }))
    .sort((left, right) =>
      right.wins - left.wins ||
      (right.pointsFor - right.pointsAgainst) - (left.pointsFor - left.pointsAgainst) ||
      left.participantId.localeCompare(right.participantId),
    )

  let rank = 0
  return ranked.map((entry, index) => {
    const difference = entry.pointsFor - entry.pointsAgainst
    const previous = ranked[index - 1]
    if (!previous ||
      previous.wins !== entry.wins ||
      previous.pointsFor - previous.pointsAgainst !== difference) {
      rank = index + 1
    }
    return { ...entry, rank }
  })
}
