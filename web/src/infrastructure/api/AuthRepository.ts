import type {
  AuthRepository as DomainAuthRepository,
  AuthenticatedUserProfile,
  LoginUserRequest,
  RegisterUserRequest,
} from '@domain/auth/AuthRepository'
import type {
  DeviceCredentials,
  Session,
  SurfaceType,
} from '@domain/auth/Session'
import type { paths } from '@shared/api/generated/identity'
import createClient from 'openapi-fetch'
import { TokenRefreshHttpError } from './AuthenticatedFetch'
import { identityBaseUrl as defaultIdentityBaseUrl } from '@shared/communication/config'

interface AuthTokenDto {
  accessToken?: string
  access_token?: string
  refreshToken?: string
  refresh_token?: string
  expiresAt?: string
  expires_at?: string
  refreshExpiresAt?: string
}

interface SessionDto extends AuthTokenDto {
  id?: string
  sessionId?: string
  session_id?: string
  kind?: string
  playerId?: string
  user?: { playerId?: string; displayName?: string }
  guest?: { playerId?: string; nickname?: string }
  surface?: SurfaceType
  device?: unknown
  createdAt?: string
  created_at?: string
  token?: AuthTokenDto
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function mapSession(dto: SessionDto, surface: SurfaceType): Session {
  const token = dto.token ?? dto
  const accessToken = token.accessToken ?? token.access_token
  if (accessToken === undefined || accessToken.trim().length === 0) {
    throw new Error('Authentication response did not contain an access token')
  }
  const id = dto.id ?? dto.sessionId ?? dto.session_id
  if (id === undefined || id.trim().length === 0) {
    throw new Error('Authentication response did not contain a session ID')
  }
  const rawKind = dto.kind?.toLowerCase()
  if (rawKind !== 'guest' && rawKind !== 'user' && rawKind !== 'device') {
    throw new Error('Authentication response did not contain a valid session kind')
  }
  const playerId = dto.user?.playerId ?? dto.guest?.playerId ?? dto.playerId
  if ((rawKind === 'guest' || rawKind === 'user') &&
    (playerId === undefined || playerId.trim().length === 0)) {
    throw new Error('Player session response did not contain a player ID')
  }
  const sessionRefreshToken = token.refreshToken ?? token.refresh_token
  if (sessionRefreshToken === undefined || sessionRefreshToken.trim().length === 0) {
    throw new Error('Authentication response did not contain a refresh token')
  }
  const deviceRecord = isRecord(dto.device) ? dto.device : undefined
  const deviceId = typeof deviceRecord?.deviceId === 'string'
    ? deviceRecord.deviceId
    : typeof deviceRecord?.id === 'string'
      ? deviceRecord.id
      : undefined
  const deviceSurface = deviceRecord?.surface === 'KIOSK'
    ? 'kiosk'
    : deviceRecord?.surface === 'PLAYER'
      ? 'player'
      : undefined
  const fallbackDeviceSurface: DeviceCredentials['surface'] =
    surface === 'player' ? 'player' : 'kiosk'
  const displayName = dto.user?.displayName ?? dto.guest?.nickname

  return {
    id,
    kind: rawKind,
    ...(playerId === undefined ? {} : { playerId }),
    ...(displayName === undefined ? {} : { displayName }),
    token: {
      accessToken,
      refreshToken: sessionRefreshToken,
      ...(token.expiresAt ?? token.expires_at
        ? { expiresAt: token.expiresAt ?? token.expires_at }
        : {}),
      ...(token.refreshExpiresAt === undefined ? {} : { refreshExpiresAt: token.refreshExpiresAt }),
    },
    surface: dto.surface ?? deviceSurface ?? surface,
    ...(deviceId === undefined
      ? {}
      : { device: { deviceId, surface: deviceSurface ?? fallbackDeviceSurface } }),
    createdAt: dto.createdAt ?? dto.created_at ?? new Date().toISOString(),
  }
}

export function createAuthRepository(
  identityBaseUrl = defaultIdentityBaseUrl,
  fetcher: typeof fetch = fetch,
  authenticatedFetcher: typeof fetch = fetcher,
): DomainAuthRepository {
  const identityClient = createClient<paths>({
    baseUrl: identityBaseUrl,
    fetch: fetcher,
  })
  const authenticatedIdentityClient = authenticatedFetcher === fetcher
    ? identityClient
    : createClient<paths>({
      baseUrl: identityBaseUrl,
      fetch: authenticatedFetcher,
    })

  return {
    async createGuestSession(nickname) {
      const result = await identityClient.POST('/sessions/guest', {
        body: { nickname },
      })
      if (result.error !== undefined) {
        throw new Error(`Identity guest session failed (HTTP ${result.response.status})`)
      }
      return mapSession(result.data, 'player')
    },
    async pairDevice(code) {
      const result = await identityClient.POST('/devices/pair', {
        body: { pairingCode: code, surface: 'KIOSK' },
      })
      if (result.error !== undefined) {
        throw new Error(`Identity device pairing failed (HTTP ${result.response.status})`)
      }
      return mapSession(result.data, 'kiosk')
    },
    async loginUser(request: LoginUserRequest) {
      const result = await identityClient.POST('/sessions', {
        body: request,
      })
      if (result.error !== undefined) {
        throw new Error(`Identity login failed (HTTP ${result.response.status})`)
      }
      return mapSession(result.data, 'player')
    },
    async registerUser(request: RegisterUserRequest) {
      const result = await authenticatedIdentityClient.POST('/users', {
        body: request,
      })
      if (result.error !== undefined) {
        throw new Error(`Identity registration failed (HTTP ${result.response.status})`)
      }
      return mapSession(result.data, 'player')
    },
    async refreshToken(refreshToken) {
      const result = await identityClient.POST('/sessions/refresh', {
        body: { refreshToken },
      })
      // An answer without a body has no `error`, only its status.
      if (result.error !== undefined || !result.response.ok) {
        throw new TokenRefreshHttpError(result.response.status)
      }
      return mapSession(result.data, 'player').token
    },
    async getCurrentUser(): Promise<AuthenticatedUserProfile> {
      const result = await authenticatedIdentityClient.GET('/users/me')
      if (result.error !== undefined) {
        throw new Error(`Identity current-user request failed (HTTP ${result.response.status})`)
      }
      return {
        id: result.data.id,
        displayName: result.data.displayName,
        email: result.data.email,
        playerId: result.data.playerId,
      }
    },
    async logout() {
      const result = await authenticatedIdentityClient.DELETE('/sessions/current')
      if (result.error !== undefined) {
        throw new Error(`Identity logout failed (HTTP ${result.response.status})`)
      }
    },
  }
}
