import { defineConfig, devices } from '@playwright/test'

// The surfaces run on the Vite dev servers with the in-memory mock services: the E2E tests need
// no backend, broker or hub. VITE_USE_MOCKS from the environment wins over any .env file.
const env = { VITE_USE_MOCKS: 'true', VITE_PLAYER_URL: 'https://play.example.test' }
const surfaces = [
  { name: 'player', port: 5173 },
  { name: 'kiosk', port: 5174 },
  { name: 'console', port: 5175 },
] as const

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: Boolean(process.env.CI),
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    trace: 'retain-on-failure',
    locale: 'it-IT',
    timezoneId: 'Europe/Rome',
  },
  projects: [
    { name: 'mobile', use: { ...devices['Pixel 7'] }, testMatch: /player\..*spec\.ts/ },
    { name: 'desktop', use: { ...devices['Desktop Chrome'] }, testIgnore: /player\..*spec\.ts/ },
  ],
  webServer: surfaces.map(({ name, port }) => ({
    command: `npm run dev:${name} -- --strictPort`,
    url: `http://localhost:${port}`,
    env,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  })),
})
