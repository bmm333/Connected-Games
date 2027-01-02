import createClient from 'openapi-fetch'
import type { DeviceRepository } from '@domain/monitoring/DeviceRepository'
import type { paths } from '@shared/api/generated/identity'
import { identityBaseUrl } from '@shared/communication/config'
import { createRetryingFetch } from '@shared/communication/retryingFetch'
import { apiError } from './apiError'

export function createDeviceRepository(
  baseUrl = identityBaseUrl,
  fetcher: typeof fetch = createRetryingFetch(),
): DeviceRepository {
  const client = createClient<paths>({ baseUrl, fetch: fetcher })

  return {
    async listVenueDevices(venueId) {
      const result = await client.GET('/venues/{venueId}/devices', {
        params: { path: { venueId } },
      })
      if (result.error !== undefined || !result.response.ok) {
        throw apiError('Unable to load the screens of the venue', result.response.status, result.error)
      }
      return result.data
    },

    async unpairDevice(deviceId) {
      const result = await client.DELETE('/devices/{deviceId}', {
        params: { path: { deviceId } },
      })
      if (result.response.status === 404) return
      if (result.error !== undefined || !result.response.ok) {
        throw apiError('Unable to unpair the screen', result.response.status, result.error)
      }
    },
  }
}
