import type {
  LeaderboardEntry,
  StatsRepository,
} from '@domain/stats/StatsRepository'
import type { ParticipantHistoryEntry } from '@domain/stats/LocalMatchHistory'

const PAGE_SIZE = 100
const PARTICIPANT_CONCURRENCY = 4

export async function loadVenueMatchHistory(
  stats: Pick<StatsRepository, 'getLeaderboard' | 'getParticipantMatches'>,
  venueId: string,
  knownLeaderboard?: readonly LeaderboardEntry[],
): Promise<readonly ParticipantHistoryEntry[]> {
  const leaderboard = knownLeaderboard ??
    await stats.getLeaderboard({ venueId, limit: 100 })
  const participants = [...new Map(
    leaderboard.map((entry) => [entry.participantId, entry]),
  ).values()]
  const history: ParticipantHistoryEntry[] = []

  async function loadParticipantHistory(
    participant: (typeof participants)[number],
  ): Promise<ParticipantHistoryEntry[]> {
    const matches: ParticipantHistoryEntry[] = []
    let offset = 0

    while (true) {
      const page = await stats.getParticipantMatches(participant.participantId, {
        venueId,
        limit: PAGE_SIZE,
        offset,
      })
      matches.push(...page.map((match) => ({
        participantId: participant.participantId,
        ...(participant.displayName
          ? { participantDisplayName: participant.displayName }
          : {}),
        match,
      })))
      if (page.length < PAGE_SIZE) return matches
      offset += page.length
    }
  }

  for (let index = 0; index < participants.length; index += PARTICIPANT_CONCURRENCY) {
    const batch = participants.slice(index, index + PARTICIPANT_CONCURRENCY)
    const histories = await Promise.all(batch.map(loadParticipantHistory))
    history.push(...histories.flat())
  }

  const unique = new Map<string, ParticipantHistoryEntry>()
  for (const entry of history) {
    unique.set(`${entry.participantId}:${entry.match.matchId}`, entry)
  }
  return [...unique.values()].sort((left, right) =>
    Date.parse(right.match.endedAt) - Date.parse(left.match.endedAt) ||
    left.match.matchId.localeCompare(right.match.matchId),
  )
}
