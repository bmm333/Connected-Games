export type SurfaceType = 'console' | 'player' | 'kiosk'

export type SessionKind = 'guest' | 'user' | 'device'

export interface AuthToken {
  accessToken: string
  refreshToken?: string
  expiresAt?: string
  /** After it the session cannot be renewed any more. */
  refreshExpiresAt?: string
}

export interface DeviceCredentials {
  deviceId: string
  surface: Exclude<SurfaceType, 'console'>
}

export interface Session {
  id: string
  kind: SessionKind
  playerId?: string
  token: AuthToken
  surface: SurfaceType
  device?: DeviceCredentials
  createdAt: string
  displayName?: string
}

const GUEST_SESSION_MS = 12 * 60 * 60 * 1000

/** True when the session is over for good. An expired access token alone can still be renewed. */
export function isSessionOver(session: Session, now = Date.now()): boolean {
  const { refreshExpiresAt } = session.token
  if (refreshExpiresAt !== undefined) return Date.parse(refreshExpiresAt) <= now
  // Saved before the expiry was kept: a guest session lasts 12 hours and is never extended.
  return session.kind === 'guest' && Date.parse(session.createdAt) + GUEST_SESSION_MS <= now
}
