import type { ConsoleLoginRequest } from '@domain/console/auth/AuthConsoleRepository'

export interface ConsoleAuthApiClient {
  login(request: ConsoleLoginRequest): Promise<unknown>
  logout(accessToken?: string, fetcher?: typeof fetch): Promise<void>
  getCurrentUser(accessToken: string, fetcher?: typeof fetch): Promise<unknown>
  refreshToken(refreshToken: string): Promise<unknown>
}
