import { DEMO, URLS, expect, test } from './support/fixtures'
import { mockGuestIdentity } from './support/identity'

test.describe('match and statistics of a player', () => {
  test('the game room shows the live score of the table', async ({ page }) => {
    await page.goto(`${URLS.player}/match/${DEMO.tableId}`)

    await expect(page.getByText('Punteggio live')).toBeVisible()
    await expect(page.getByRole('heading', { name: 'Primo a 10' })).toBeVisible()
    await expect(page.getByText('In corso')).toBeVisible()
    await expect(page.getByTestId('home-points')).toHaveText('7')
    await expect(page.getByTestId('away-points')).toHaveText('5')
  })

  test('a guest without matches sees empty statistics', async ({ page }) => {
    await mockGuestIdentity(page)
    const guestRequest = page.waitForRequest('**/api/identity/sessions/guest')
    await page.goto(`${URLS.player}/`)

    await page.getByLabel('Nickname').fill('Tester')
    await page.getByRole('button', { name: 'Continua come guest' }).click()
    expect((await guestRequest).postDataJSON()).toEqual({ nickname: 'Tester' })

    await page.getByRole('link', { name: 'Statistiche' }).first().click()
    await expect(page.getByRole('heading', { name: 'Le tue statistiche' })).toBeVisible()
    await expect(page.getByText('Nessuna partita completata finora.')).toBeVisible()
    await expect(page.getByText('Nessuna partita nello storico.')).toBeVisible()
  })

  test('statistics without a session ask to sign in', async ({ page }) => {
    await page.goto(`${URLS.player}/statistics`)

    await expect(page.getByText('Crea una sessione guest o accedi al tuo profilo')).toBeVisible()
    await expect(page.getByRole('link', { name: 'Continua come guest' })).toBeVisible()
  })
})
