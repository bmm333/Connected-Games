import { expect, test as base } from '@playwright/test'

// Ids of the demo data of the mock services (src/infrastructure/mock/MockCommunicationServices.ts).
export const DEMO = {
  venueId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10',
  tableId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13',
  tableCode: 'DEMO01',
} as const

export const URLS = {
  player: 'http://localhost:5173/#',
  kiosk: 'http://localhost:5174/#',
  console: 'http://localhost:5175/#',
} as const

/** Fails a test when the page logs an error or throws: a broken screen must not pass silently. */
export const test = base.extend<{ pageErrors: void }>({
  pageErrors: [async ({ page }, use) => {
    const errors: string[] = []
    page.on('pageerror', (error) => errors.push(error.message))
    page.on('console', (message) => {
      if (message.type() === 'error') errors.push(message.text())
    })
    await use()
    expect(errors, 'errors logged by the page').toEqual([])
  }, { auto: true }],
})

export { expect }
