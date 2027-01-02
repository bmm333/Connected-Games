import { describe, expect, it } from 'vitest'
import { mapConsoleUserSession, mapCurrentUserSession, permissionsForRole } from './mappers'

describe('Console identity role mapping', () => {
  it('grants tournament write access to venue managers, not unrelated roles', () => {
    expect(permissionsForRole('venue_manager')).toContain('tournaments:write')
    expect(permissionsForRole('game_admin')).not.toContain('tournaments:write')
    expect(permissionsForRole('platform_admin')).not.toContain('tournaments:write')
  })

  it('lets only the platform admin and the venue manager open the devices page', () => {
    expect(permissionsForRole('platform_admin')).toEqual(expect.arrayContaining(['devices:read', 'devices:write']))
    expect(permissionsForRole('venue_manager')).toEqual(expect.arrayContaining(['devices:read', 'devices:write']))
    expect(permissionsForRole('game_admin')).not.toContain('devices:read')
    expect(permissionsForRole('game_admin')).not.toContain('devices:write')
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

  it('keeps every venue managed by the user, in role order', () => {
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
        roles: [
          { role: 'PLAYER' },
          { role: 'VENUE_MANAGER', venueId: 'venue-2', organizationId: 'organization-1' },
          { role: 'VENUE_MANAGER', venueId: 'venue-1', organizationId: 'organization-1' },
          { role: 'VENUE_MANAGER', venueId: 'venue-2', organizationId: 'organization-1' },
        ],
      },
    })

    expect(session.user.venueIds).toEqual(['venue-2', 'venue-1'])
    expect(session.user.venueId).toBe('venue-2')
    expect(session.user.organizationId).toBe('organization-1')
  })

  it('gives an empty venue list to a user who manages no venue', () => {
    const stored = mapConsoleUserSession({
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
        roles: [{ role: 'VENUE_MANAGER', venueId: 'venue-1', organizationId: 'organization-1' }],
      },
    })

    const session = mapCurrentUserSession(stored, {
      id: 'user-1',
      email: 'admin@example.com',
      displayName: 'Platform Admin',
      roles: [{ role: 'PLATFORM_ADMIN' }],
    })

    expect(session.user.venueIds).toEqual([])
    expect(session.user.venueId).toBeUndefined()
    expect(session.role).toBe('platform_admin')
  })
})
