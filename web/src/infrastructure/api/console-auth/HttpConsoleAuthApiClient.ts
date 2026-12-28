import createClient from 'openapi-fetch'
import type { ConsoleLoginRequest } from '@domain/console/auth/AuthConsoleRepository'
import type { paths } from '@shared/api/generated/identity'
import { TokenRefreshHttpError } from '../AuthenticatedFetch'
import type { ConsoleAuthApiClient } from './ConsoleAuthApiClient'
import { identityBaseUrl } from '@shared/communication/config'

export function createHttpConsoleAuthApiClient(
  baseUrl = identityBaseUrl,
): ConsoleAuthApiClient {
  const client = createClient<paths>({ baseUrl })

  return {
    async login(payload: ConsoleLoginRequest) {
      const result = await client.POST('/sessions', { body: payload })
      if (result.error !== undefined) {
        throw new Error(`Identity login failed (HTTP ${result.response.status})`)
      }
      return result.data
    },
    async logout(accessToken, fetcher) {
      const requestClient = fetcher
        ? createClient<paths>({ baseUrl, fetch: fetcher })
        : client
      const result = await requestClient.DELETE('/sessions/current', {
        headers: accessToken
          ? { Authorization: `Bearer ${accessToken}` }
          : undefined,
      })
      if (result.error !== undefined) {
        throw new Error(`Identity logout failed (HTTP ${result.response.status})`)
      }
    },
    async getCurrentUser(accessToken, fetcher) {
      const requestClient = fetcher
        ? createClient<paths>({ baseUrl, fetch: fetcher })
        : client
      const result = await requestClient.GET('/users/me', {
        headers: { Authorization: `Bearer ${accessToken}` },
      })
      if (result.error !== undefined) {
        throw new Error(
          `Identity session validation failed (HTTP ${result.response.status})`,
        )
      }
      return result.data
    },
    async refreshToken(refreshToken) {
      const result = await client.POST('/sessions/refresh', {
        body: { refreshToken },
      })
      // An answer without a body has no `error`, only its status.
      if (result.error !== undefined || !result.response.ok) {
        throw new TokenRefreshHttpError(result.response.status)
      }
      return result.data
    },
  }
}
