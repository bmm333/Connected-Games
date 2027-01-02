import createClient from 'openapi-fetch'
import type { MonitoringRepository } from '@domain/monitoring/MonitoringRepository'
import type { paths } from '@shared/api/generated/match'
import { apiUrl, communicationConfig, communicationRoutes } from '@shared/communication/config'
import { createRetryingFetch } from '@shared/communication/retryingFetch'
import { apiError } from './apiError'

export function createMonitoringRepository(
  baseUrl = apiUrl(communicationConfig.apiBaseUrl, communicationRoutes.match),
  fetcher: typeof fetch = createRetryingFetch(),
): MonitoringRepository {
  const client = createClient<paths>({ baseUrl, fetch: fetcher })

  return {
    async getVenueHub(venueId) {
      const result = await client.GET('/venues/{venueId}/hub', {
        params: { path: { venueId } },
      })
      if (result.response.status === 404) return undefined
      if (result.error !== undefined || !result.response.ok) {
        throw apiError('Unable to load the hub of the venue', result.response.status, result.error)
      }
      return result.data
    },

    async listTablesActivity(venueId) {
      const result = await client.GET('/venues/{venueId}/tables/activity', {
        params: { path: { venueId } },
      })
      if (result.error !== undefined || !result.response.ok) {
        throw apiError('Unable to load the activity of the tables', result.response.status, result.error)
      }
      return result.data
    },

    async listHubs() {
      const result = await client.GET('/hubs')
      if (result.error !== undefined || !result.response.ok) {
        throw apiError('Unable to load the hubs', result.response.status, result.error)
      }
      return result.data
    },
  }
}
