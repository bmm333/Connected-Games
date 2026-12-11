import { describe, expect, it } from 'vitest'
import { mapConsoleUserSession, permissionsForRole } from './mappers'

describe('Console identity role mapping', () => {
  it('grants tournament write access to venue managers, not unrelated roles', () => {
    expect(permissionsForRole('venue_manager')).toContain('tournaments:write')
    expect(permissionsForRole('game_admin')).not.toContain('tournaments:write')
    expect(permissionsForRole('platform_admin')).not.toContain('tournaments:write')
  })

  it('keeps tournament access when a user has a higher-priority role too', () => {
    const session = mapConsoleUserSession({
      kind: 'USER',
      id: 'session-1',
      accessToken: 'access-token',
      refreshToken: 'refresh-token',
      expiresAt: '2027-01-01T00:00:00.000Z',
      refreshExpiresAt: '2027-02-01T00:00:00.000Z',
      user: {
        id: 'user-1',
        email: 'manager@example.com',
        displayName: 'Venue Manager',
        playerId: 'player-1',
        roles: [
          { role: 'GAME_ADMIN' },
          {
            role: 'VENUE_MANAGER',
            venueId: 'venue-1',
            organizationId: 'organization-1',
          },
        ],
      },
    })

    expect(session.role).toBe('game_admin')
    expect(session.permissions).toContain('tournaments:write')
  })
})
