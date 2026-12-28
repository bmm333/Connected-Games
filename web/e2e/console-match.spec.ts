import type { Page } from '@playwright/test'
import { URLS, expect, test } from './support/fixtures'
import { mockConsoleIdentity } from './support/identity'

async function signIn(page: Page) {
  await mockConsoleIdentity(page)
  await page.goto(`${URLS.console}/login`)
  await page.getByLabel('Email').fill('admin@e2e.test')
  await page.getByRole('textbox', { name: 'Password' }).fill('e2e-password')
  await page.getByRole('button', { name: 'Accedi' }).click()
  await expect(page.getByText('Admin E2E').first()).toBeVisible()
  return page.getByRole('navigation', { name: 'Navigazione Console' }).first()
}

test.describe('console match and statistics', () => {
  test('a venue with no completed match has no statistics', async ({ page }) => {
    const menu = await signIn(page)

    await menu.getByRole('link', { name: 'Statistiche' }).click()

    await expect(page.getByText('Nessuna statistica disponibile per questo locale.')).toBeVisible()
  })

  test('a match played with the simulator ends at 10 and shows up in the statistics', async ({ page }) => {
    const menu = await signIn(page)

    // The mock services live in the page: move with the menu, a reload would lose the match.
    await menu.getByRole('link', { name: 'Simulatore' }).click()
    await page.getByRole('button', { name: 'Avvia partita' }).first().click()
    const goalRed = page.getByRole('button', { name: 'Gol rosso' })
    const goalBlue = page.getByRole('button', { name: 'Gol blu' })
    for (let goal = 0; goal < 2; goal += 1) {
      await expect(goalBlue).toBeEnabled()
      await goalBlue.click()
    }
    for (let goal = 0; goal < 10; goal += 1) {
      await expect(goalRed).toBeEnabled()
      await goalRed.click()
    }
    // At 10 the simulator ends the match and the table can start a new one.
    await expect(page.getByRole('button', { name: 'Avvia partita' })).toHaveCount(2)
    await expect(goalRed).toBeHidden()

    await menu.getByRole('link', { name: 'Statistiche' }).click()
    await expect(page.getByText('Partite giocate').locator('..')).toContainText('1')
    await expect(page.getByText('Punti totali').locator('..')).toContainText('12')
    await expect(page.getByText('Calciobalilla')).toBeVisible()
  })
})
