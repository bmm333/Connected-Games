import type { Page } from '@playwright/test'

// The mock services of the app (VITE_USE_MOCKS) cover catalog, match, stats and tournaments, but
// the sign-in still calls identity. These answers follow contracts/openapi/identity.yaml.

export const GUEST_PLAYER_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f20'
export const ORGANIZATION_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f11'

const inOneHour = () => new Date(Date.now() + 3_600_000).toISOString()
const inOneDay = () => new Date(Date.now() + 86_400_000).toISOString()

function sessionBase(kind: 'GUEST' | 'USER') {
  return {
    id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f21',
    kind,
    accessToken: `e2e-${kind.toLowerCase()}-access-token`,
    expiresAt: inOneHour(),
    refreshToken: `e2e-${kind.toLowerCase()}-refresh-token`,
    refreshExpiresAt: inOneDay(),
  }
}

const platformAdmin = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f22',
  email: 'admin@e2e.test',
  displayName: 'Admin E2E',
  playerId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f23',
  roles: [{ role: 'PLATFORM_ADMIN' }],
}

/** Answers the identity calls of a guest sign-in on the player surface. */
export async function mockGuestIdentity(page: Page) {
  await page.route('**/api/identity/sessions/guest', async (route) => {
    const { nickname } = route.request().postDataJSON() as { nickname: string }
    await route.fulfill({
      status: 201,
      json: { ...sessionBase('GUEST'), guest: { playerId: GUEST_PLAYER_ID, nickname } },
    })
  })
}

/** Answers the identity calls of a console sign-in as a platform admin. */
export async function mockConsoleIdentity(page: Page) {
  await page.route('**/api/identity/sessions', (route) =>
    route.fulfill({ status: 201, json: { ...sessionBase('USER'), user: platformAdmin } }))
  await page.route('**/api/identity/users/me', (route) =>
    route.fulfill({ status: 200, json: platformAdmin }))
  await page.route('**/api/identity/sessions/current', (route) => route.fulfill({ status: 204 }))
}
