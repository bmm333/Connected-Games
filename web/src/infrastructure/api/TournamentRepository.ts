import createClient from 'openapi-fetch'
import type { TournamentRepository as DomainTournamentRepository } from '@domain/tournament/TournamentRepository'
import type { paths } from '@shared/api/generated/tournament'
import { apiUrl, communicationConfig, communicationRoutes } from '@shared/communication/config'
import { createRetryingFetch } from '@shared/communication/retryingFetch'

export function createTournamentRepository(
  baseUrl = apiUrl(communicationConfig.apiBaseUrl, communicationRoutes.tournament),
  fetcher: typeof fetch = createRetryingFetch(),
): DomainTournamentRepository {
  const client = createClient<paths>({ baseUrl, fetch: fetcher })

  return {
    async listTournaments(filters = {}) {
      const result = await client.GET('/tournaments', {
        params: {
          query: {
            status: filters.status,
            gameTypeId: filters.gameTypeId,
            venueId: filters.venueId,
            organizationId: filters.organizationId,
            mine: filters.mine,
            limit: filters.limit,
            offset: filters.offset,
          },
        },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to load tournaments (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async getTournament(tournamentId) {
      const result = await client.GET('/tournaments/{tournamentId}', {
        params: { path: { tournamentId } },
      })
      if (result.response.status === 404) return undefined
      if (result.error !== undefined) {
        throw new Error(`Unable to load tournament (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async listRegistrations(tournamentId, pagination = {}) {
      const result = await client.GET('/tournaments/{tournamentId}/registrations', {
        params: {
          path: { tournamentId },
          query: { limit: pagination.limit, offset: pagination.offset },
        },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to load tournament registrations (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async listMatches(tournamentId, filters = {}) {
      const result = await client.GET('/tournaments/{tournamentId}/matches', {
        params: {
          path: { tournamentId },
          query: {
            round: filters.round,
            status: filters.status,
            participantId: filters.participantId,
            limit: filters.limit,
            offset: filters.offset,
          },
        },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to load tournament matches (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async getMatch(tournamentId, tournamentMatchId) {
      const result = await client.GET(
        '/tournaments/{tournamentId}/matches/{tournamentMatchId}',
        { params: { path: { tournamentId, tournamentMatchId } } },
      )
      if (result.response.status === 404) return undefined
      if (result.error !== undefined) {
        throw new Error(`Unable to load tournament match (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async getStandings(tournamentId) {
      const result = await client.GET('/tournaments/{tournamentId}/standings', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to load tournament standings (HTTP ${result.response.status})`)
      }
      return result.data
    },
  }
}
