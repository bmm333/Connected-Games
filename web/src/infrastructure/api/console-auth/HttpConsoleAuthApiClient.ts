import createClient from 'openapi-fetch'
import type { ConsoleLoginRequest } from '@domain/console/auth/AuthConsoleRepository'
import type { paths } from '@shared/api/generated/identity'
import type { ConsoleAuthApiClient } from './ConsoleAuthApiClient'
import { identityBaseUrl } from '@shared/communication/config'

export function createHttpConsoleAuthApiClient(
  baseUrl = identityBaseUrl,
): ConsoleAuthApiClient {
  const client = createClient<paths>({ baseUrl, credentials: 'include' })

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
        ? createClient<paths>({ baseUrl, credentials: 'include', fetch: fetcher })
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
        ? createClient<paths>({ baseUrl, credentials: 'include', fetch: fetcher })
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
      if (result.error !== undefined) {
        throw new Error(
          `Identity token refresh failed (HTTP ${result.response.status})`,
        )
      }
      return result.data
    },
  }
}
