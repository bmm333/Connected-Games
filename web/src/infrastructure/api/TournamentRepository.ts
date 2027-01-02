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

function problemDetail(error: unknown): string | undefined {
  if (
    typeof error !== 'object' ||
    error === null ||
    !('detail' in error) ||
    typeof error.detail !== 'string'
  ) {
    return undefined
  }
  const detail = error.detail.trim()
  return detail.length > 0 ? detail : undefined
}

function apiError(operation: string, status: number, error: unknown): Error {
  const detail = problemDetail(error)
  return new Error(
    `${operation} (HTTP ${status})${detail === undefined ? '' : `: ${detail}`}`,
  )
}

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
        throw apiError('Unable to load tournaments', result.response.status, result.error)
      }
      return result.data
    },

    async getTournament(tournamentId) {
      const result = await client.GET('/tournaments/{tournamentId}', {
        params: { path: { tournamentId } },
      })
      if (result.response.status === 404) return undefined
      if (result.error !== undefined) {
        throw apiError('Unable to load tournament', result.response.status, result.error)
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
        throw apiError(
          'Unable to load tournament registrations',
          result.response.status,
          result.error,
        )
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
            venueId: filters.venueId,
            limit: filters.limit,
            offset: filters.offset,
          },
        },
      })
      if (result.error !== undefined) {
        throw apiError(
          'Unable to load tournament matches',
          result.response.status,
          result.error,
        )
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
        throw apiError('Unable to load tournament match', result.response.status, result.error)
      }
      return result.data
    },

    async getStandings(tournamentId) {
      const result = await client.GET('/tournaments/{tournamentId}/standings', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw apiError(
          'Unable to load tournament standings',
          result.response.status,
          result.error,
        )
      }
      return result.data
    },

    async createTournament(request: TournamentCreateRequest, idempotencyKey = createUuidV7()) {
      const result = await client.POST('/tournaments', {
        params: { header: { 'Idempotency-Key': idempotencyKey } },
        body: { ...request, venueIds: [...request.venueIds] },
      })
      if (result.error !== undefined) {
        throw apiError('Unable to create tournament', result.response.status, result.error)
      }
      return result.data
    },

    async updateTournament(tournamentId, changes: TournamentUpdateRequest) {
      const result = await client.PATCH('/tournaments/{tournamentId}', {
        params: { path: { tournamentId } },
        body: {
          ...changes,
          venueIds: changes.venueIds === undefined ? undefined : [...changes.venueIds],
        },
      })
      if (result.error !== undefined) {
        throw apiError('Unable to update tournament', result.response.status, result.error)
      }
      return result.data
    },

    async deleteTournament(tournamentId) {
      const result = await client.DELETE('/tournaments/{tournamentId}', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw apiError('Unable to delete tournament', result.response.status, result.error)
      }
    },

    async publishTournament(tournamentId) {
      const result = await client.POST('/tournaments/{tournamentId}/publish', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw apiError('Unable to publish tournament', result.response.status, result.error)
      }
      return result.data
    },

    async startTournament(tournamentId) {
      const result = await client.POST('/tournaments/{tournamentId}/start', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw apiError('Unable to start tournament', result.response.status, result.error)
      }
      return result.data
    },

    async cancelTournament(tournamentId) {
      const result = await client.POST('/tournaments/{tournamentId}/cancel', {
        params: { path: { tournamentId } },
      })
      if (result.error !== undefined) {
        throw apiError('Unable to cancel tournament', result.response.status, result.error)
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
        throw apiError(
          'Unable to register tournament participant',
          result.response.status,
          result.error,
        )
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
        throw apiError(
          'Unable to update registration seed',
          result.response.status,
          result.error,
        )
      }
      return result.data
    },

    async withdrawRegistration(tournamentId, registrationId) {
      const result = await client.DELETE(
        '/tournaments/{tournamentId}/registrations/{registrationId}',
        { params: { path: { tournamentId, registrationId } } },
      )
      if (result.error !== undefined) {
        throw apiError(
          'Unable to withdraw tournament registration',
          result.response.status,
          result.error,
        )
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
        throw apiError(
          'Unable to set tournament match result',
          result.response.status,
          result.error,
        )
      }
      return result.data
    },

    async putMatchOnTable(tournamentId, tournamentMatchId, table) {
      const result = await client.PUT(
        '/tournaments/{tournamentId}/matches/{tournamentMatchId}/table',
        {
          params: { path: { tournamentId, tournamentMatchId } },
          body: { venueId: table.venueId, tableId: table.tableId },
        },
      )
      if (result.error !== undefined) {
        throw apiError(
          'Unable to put the tournament match on the table',
          result.response.status,
          result.error,
        )
      }
      return result.data
    },

    async freeMatchTable(tournamentId, tournamentMatchId) {
      const result = await client.DELETE(
        '/tournaments/{tournamentId}/matches/{tournamentMatchId}/table',
        { params: { path: { tournamentId, tournamentMatchId } } },
      )
      if (result.error !== undefined) {
        throw apiError(
          'Unable to free the table of the tournament match',
          result.response.status,
          result.error,
        )
      }
      return result.data
    },

    async listRejectedResults(tournamentId, pagination = {}) {
      const result = await client.GET('/tournaments/{tournamentId}/rejected-results', {
        params: {
          path: { tournamentId },
          query: { limit: pagination.limit, offset: pagination.offset },
        },
      })
      if (result.error !== undefined) {
        throw apiError(
          'Unable to load the rejected results',
          result.response.status,
          result.error,
        )
      }
      return result.data
    },
  }
}
