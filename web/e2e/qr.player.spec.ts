import { DEMO, URLS, expect, test } from './support/fixtures'
import { mockGuestIdentity } from './support/identity'

test.describe('QR code of a table', () => {
  test('the link of the QR code opens the table with its venue and game', async ({ page }) => {
    await page.goto(`${URLS.player}/table/${DEMO.tableCode}`)

    await expect(page.getByRole('heading', { name: 'Arena Demo' })).toBeVisible()
    await expect(page.getByText('Tavolo Demo · Calciobalilla')).toBeVisible()
  })

  test('the code printed under the QR code can be typed by hand', async ({ page }) => {
    await page.goto(`${URLS.player}/scan-table`)

    await page.getByLabel('Codice tavolo').fill('demo01')
    await page.getByRole('button', { name: 'Cerca tavolo' }).click()

    await expect(page).toHaveURL(/#\/table\/demo01$/)
    await expect(page.getByRole('heading', { name: 'Arena Demo' })).toBeVisible()
  })

  test('a chess board has no live match to watch', async ({ page }) => {
    await page.goto(`${URLS.player}/table/DEMO02`)

    await expect(page.getByText('Scacchiera Demo · Scacchi')).toBeVisible()
    await expect(page.getByText('Questo tavolo non ha una partita da seguire in diretta.')).toBeVisible()
    await expect(page.getByRole('link', { name: 'Guarda la partita' })).toBeHidden()
  })

  test('a code of no table says so and leads back', async ({ page }) => {
    await page.goto(`${URLS.player}/table/NOPE00`)

    // The catalog query is retried before it gives up.
    await expect(page.getByRole('alert')).toHaveText('Impossibile trovare il tavolo.', { timeout: 15_000 })
    await expect(page.getByRole('link', { name: 'Torna alla lobby' })).toBeVisible()
  })

  test('a guest reaches the table from the lobby', async ({ page }) => {
    await mockGuestIdentity(page)
    await page.goto(`${URLS.player}/`)

    await page.getByLabel('Nickname').fill('Tester')
    await page.getByRole('button', { name: 'Continua come guest' }).click()

    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()
    await page.getByRole('link', { name: 'Dettagli' }).first().click()
    await expect(page).toHaveURL(new RegExp(`#/table/${DEMO.tableCode}$`))
    await expect(page.getByText('Tavolo Demo · Calciobalilla')).toBeVisible()
  })

  test('a guest who watches a match goes back to the lobby still signed in', async ({ page }) => {
    await mockGuestIdentity(page)
    await page.goto(`${URLS.player}/`)
    await page.getByLabel('Nickname').fill('Tester')
    await page.getByRole('button', { name: 'Continua come guest' }).click()

    await page.getByRole('link', { name: 'Dettagli' }).first().click()
    await page.getByRole('link', { name: 'Torna alla lobby' }).click()
    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()

    await page.getByRole('link', { name: 'Dettagli' }).first().click()
    await page.getByRole('link', { name: 'Guarda la partita' }).click()
    await expect(page.getByTestId('home-points')).toHaveText('7')
    await page.getByRole('link', { name: 'Torna alla lobby' }).click()
    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()

    // The entry page does not ask again for a nickname to who has a session.
    await page.goto(`${URLS.player}/`)
    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()
  })
})
