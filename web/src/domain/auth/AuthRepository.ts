import type { AuthToken, Session } from './Session'

export interface RegisterUserRequest {
  readonly displayName: string
  readonly email: string
  readonly password: string
}

export interface LoginUserRequest {
  readonly email: string
  readonly password: string
}

export interface AuthenticatedUserProfile {
  readonly id: string
  readonly displayName: string
  readonly email: string
  readonly playerId: string
}

export interface AuthRepository {
  createGuestSession(nickname: string): Promise<Session>
  pairDevice(code: string): Promise<Session>
  loginUser(request: LoginUserRequest): Promise<Session>
  registerUser(request: RegisterUserRequest): Promise<Session>
  refreshToken(refreshToken: string): Promise<AuthToken>
  getCurrentUser(): Promise<AuthenticatedUserProfile>
  logout(): Promise<void>
}
