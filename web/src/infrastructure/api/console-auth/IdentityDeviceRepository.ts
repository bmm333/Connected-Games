import createClient from 'openapi-fetch'
import type { paths } from '@shared/api/generated/identity'
import { identityBaseUrl } from '@shared/communication/config'

export interface DevicePairingCode {
  readonly code: string
  readonly expiresAt: string
}

export function createIdentityDeviceRepository(
  fetcher: typeof fetch,
  baseUrl = identityBaseUrl,
) {
  const client = createClient<paths>({ baseUrl, fetch: fetcher })

  return {
    async createPairingCode(venueId: string, tableId: string): Promise<DevicePairingCode> {
      const result = await client.POST('/devices/pairing-codes', {
        body: { venueId, tableId, surface: 'KIOSK' },
      })
      if (result.error !== undefined) {
        throw new Error(
          `Identity pairing-code request failed (HTTP ${result.response.status})`,
        )
      }
      return result.data
    },
  }
}
