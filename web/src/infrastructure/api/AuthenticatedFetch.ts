export interface AuthenticatedToken {
  readonly accessToken: string
  readonly refreshToken?: string
}

export interface AuthenticatedSession {
  readonly token: AuthenticatedToken
}

export interface AuthenticatedFetchOptions<TSession extends AuthenticatedSession> {
  readonly getSession: () => Promise<TSession | undefined>
  readonly refreshToken?: (refreshToken: string) => Promise<AuthenticatedToken>
  readonly saveSession?: (session: TSession) => Promise<void>
  readonly onUnauthorized: () => void | Promise<void>
  readonly fetcher?: typeof fetch
}

/** The answer of Identity to a refresh that did not work. */
export class TokenRefreshHttpError extends Error {
  readonly status: number

  constructor(status: number) {
    super(`Identity token refresh failed (HTTP ${status})`)
    this.name = 'TokenRefreshHttpError'
    this.status = status
  }

  /** Only these say that the token is not good. A 429, a 5xx or no network say nothing about it. */
  get isRefused(): boolean {
    return this.status === 400 || this.status === 401
  }
}

/** The session is over: Identity refused to renew it. */
export class AuthenticationRefreshError extends Error {
  constructor(cause: unknown) {
    super('Unable to refresh the authenticated session', { cause })
    this.name = 'AuthenticationRefreshError'
  }
}

export function createAuthenticatedFetch<TSession extends AuthenticatedSession>(
  options: AuthenticatedFetchOptions<TSession>,
): typeof fetch {
  const fetcher = options.fetcher ?? fetch
  const refreshToken = options.refreshToken
  const saveSession = options.saveSession
  const refreshInFlight = new Map<string, Promise<TSession>>()
  let lastRefresh: { readonly expiredAccessToken: string; readonly session: TSession } | undefined

  return async (input, init) => {
    const session = await options.getSession()
    const sessionRefreshToken = session?.token.refreshToken
    const headers = new Headers(input instanceof Request ? input.headers : undefined)
    new Headers(init?.headers).forEach((value, key) => headers.set(key, value))
    if (session?.token.accessToken !== undefined) {
      headers.set('Authorization', `Bearer ${session.token.accessToken}`)
    }

    const fetchInput = input instanceof Request ? input.clone() : input
    const retryInput = input instanceof Request ? input.clone() : input
    let response = await fetcher(fetchInput, { ...init, headers })
    if (
      response.status !== 401 ||
      session === undefined ||
      sessionRefreshToken === undefined ||
      refreshToken === undefined ||
      saveSession === undefined
    ) {
      if (response.status === 401) options.onUnauthorized()
      return response
    }

    const expiredAccessToken = session.token.accessToken
    let refreshed = lastRefresh?.expiredAccessToken === expiredAccessToken
      ? lastRefresh.session
      : undefined
    let refreshPromise = refreshInFlight.get(expiredAccessToken)
    if (refreshed === undefined && refreshPromise === undefined) {
      const currentSession = session
      refreshPromise = (async () => {
        const token = await refreshToken(sessionRefreshToken)
        const updatedSession = {
          ...currentSession,
          token: { ...currentSession.token, ...token },
        } as TSession
        await saveSession(updatedSession)
        lastRefresh = { expiredAccessToken, session: updatedSession }
        return updatedSession
      })().finally(() => {
        refreshInFlight.delete(expiredAccessToken)
      })
      refreshInFlight.set(expiredAccessToken, refreshPromise)
    }

    if (refreshed === undefined) {
      if (refreshPromise === undefined) {
        throw new Error('Authenticated request could not start a token refresh')
      }
      try {
        refreshed = await refreshPromise
      } catch (error) {
        // The session is still good: this request fails, and the next one tries again.
        if (!(error instanceof TokenRefreshHttpError && error.isRefused)) throw error
        // Before the error: who gets it must not find the old session.
        await options.onUnauthorized()
        throw new AuthenticationRefreshError(error)
      }
    }
    const retryHeaders = new Headers(headers)
    retryHeaders.set('Authorization', `Bearer ${refreshed.token.accessToken}`)
    response = await fetcher(retryInput, { ...init, headers: retryHeaders })
    if (response.status === 401) options.onUnauthorized()
    return response
  }
}
