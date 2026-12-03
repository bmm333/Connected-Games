import createClient from 'openapi-fetch'
import type {
  TournamentCreateRequest,
  TournamentManualResult,
  TournamentRepository as DomainTournamentRepository,
  TournamentRegistrationRequest,
  TournamentUpdateRequest,
} from '@domain/tournament/TournamentRepository'
import { createUuidV7 } from '@domain/simulator'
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

    async createTournament(request: TournamentCreateRequest) {
      const result = await client.POST('/tournaments', {
        params: { header: { 'Idempotency-Key': createUuidV7() } },
        body: { ...request },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to create tournament (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async updateTournament(tournamentId, changes: TournamentUpdateRequest) {
      const result = await client.PATCH('/tournaments/{tournamentId}', {
        params: { path: { tournamentId } },
        body: changes,
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to update tournament (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async deleteTournament(tournamentId) {
      const result = await client.DELETE('/tournaments/{tournamentId}', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to delete tournament (HTTP ${result.response.status})`)
      }
    },

    async publishTournament(tournamentId) {
      const result = await client.POST('/tournaments/{tournamentId}/publish', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to publish tournament (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async startTournament(tournamentId) {
      const result = await client.POST('/tournaments/{tournamentId}/start', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to start tournament (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async cancelTournament(tournamentId) {
      const result = await client.POST('/tournaments/{tournamentId}/cancel', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to cancel tournament (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async registerParticipant(tournamentId, request: TournamentRegistrationRequest) {
      const result = await client.POST('/tournaments/{tournamentId}/registrations', {
        params: {
          path: { tournamentId },
          header: { 'Idempotency-Key': createUuidV7() },
        },
        body: {
          displayName: request.displayName,
          ...(request.members ? { members: [...request.members] } : {}),
        },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to register tournament participant (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async updateRegistrationSeed(tournamentId, registrationId, seed) {
      const result = await client.PATCH(
        '/tournaments/{tournamentId}/registrations/{registrationId}',
        {
          params: { path: { tournamentId, registrationId } },
          body: { seed },
        },
      )
      if (result.error !== undefined) {
        throw new Error(`Unable to update registration seed (HTTP ${result.response.status})`)
      }
      return result.data
    },

    async withdrawRegistration(tournamentId, registrationId) {
      const result = await client.DELETE(
        '/tournaments/{tournamentId}/registrations/{registrationId}',
        { params: { path: { tournamentId, registrationId } } },
      )
      if (result.error !== undefined) {
        throw new Error(`Unable to withdraw tournament registration (HTTP ${result.response.status})`)
      }
    },

    async setMatchResult(tournamentId, tournamentMatchId, resultBody: TournamentManualResult) {
      const result = await client.PUT(
        '/tournaments/{tournamentId}/matches/{tournamentMatchId}/result',
        {
          params: { path: { tournamentId, tournamentMatchId } },
          body: resultBody,
        },
      )
      if (result.error !== undefined) {
        throw new Error(`Unable to set tournament match result (HTTP ${result.response.status})`)
      }
      return result.data
    },
  }
}
