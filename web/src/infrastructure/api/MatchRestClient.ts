import { communicationRoutes, apiUrl } from '@shared/communication/config'
import { createRetryingFetch } from '@shared/communication/retryingFetch'
import type { Match, MatchRestClient, MatchTimelineEntry } from '@domain/simulator'
import { parseMatch } from '@infrastructure/realtime/MqttEventParser'

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function parseTimeline(value: unknown): readonly MatchTimelineEntry[] {
  if (!Array.isArray(value)) {
    throw new Error('Invalid match timeline: expected an array')
  }
  return value.map((entry, index) => {
    if (!isRecord(entry) ||
      typeof entry.seq !== 'number' ||
      !Number.isInteger(entry.seq) ||
      entry.seq < 1 ||
      (entry.type !== 'MatchStarted' &&
        entry.type !== 'GoalScored' &&
        entry.type !== 'MatchEnded') ||
      typeof entry.occurredAt !== 'string' ||
      Number.isNaN(Date.parse(entry.occurredAt)) ||
      (entry.side !== undefined && entry.side !== 'RED' && entry.side !== 'BLUE')) {
      throw new Error(`Invalid match timeline entry at index ${index}`)
    }

    return {
      seq: entry.seq,
      type: entry.type,
      occurredAt: entry.occurredAt,
      ...(entry.side === 'RED' || entry.side === 'BLUE'
        ? { side: entry.side }
        : {}),
    }
  })
}

export function createMatchRestClient(
  baseUrl: string,
  fetcher: typeof fetch = createRetryingFetch(),
): MatchRestClient {
  return {
    async getCurrentMatch(tableId): Promise<Match | undefined> {
      const response = await fetcher(
        apiUrl(baseUrl, `${communicationRoutes.match}${communicationRoutes.matchCurrent(tableId)}`),
        { headers: { Accept: 'application/json' } },
      )
      if (response.status === 404) return undefined
      if (!response.ok) {
        throw new Error(`Unable to load current match (HTTP ${response.status})`)
      }
      return parseMatch(await response.json())
    },
    async getMatch(matchId) {
      const response = await fetcher(
        apiUrl(baseUrl, `${communicationRoutes.match}/matches/${encodeURIComponent(matchId)}`),
        { headers: { Accept: 'application/json' } },
      )
      if (response.status === 404) return undefined
      if (!response.ok) {
        throw new Error(`Unable to load match (HTTP ${response.status})`)
      }
      return parseMatch(await response.json())
    },
    async getMatchTimeline(matchId) {
      const response = await fetcher(
        apiUrl(baseUrl, `${communicationRoutes.match}/matches/${encodeURIComponent(matchId)}/timeline`),
        { headers: { Accept: 'application/json' } },
      )
      if (response.status === 404) return undefined
      if (!response.ok) {
        throw new Error(`Unable to load match timeline (HTTP ${response.status})`)
      }
      return parseTimeline(await response.json())
    },
  }
}
