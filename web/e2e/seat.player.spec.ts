import { DEMO, URLS, expect, test } from './support/fixtures'
import { mockGuestIdentity } from './support/identity'

test.describe('seat at a table', () => {
  test('a visitor takes a seat from the QR code, comes back to it and leaves it', async ({ page }) => {
    await mockGuestIdentity(page)
    await page.goto(`${URLS.player}/table/${DEMO.tableCode}?join=DEMO`)

    await page.getByLabel('Nome in partita').fill('Tester')
    await page.getByRole('button', { name: 'Lato rosso' }).click()
    await expect(page.getByRole('heading', { name: 'Il tuo posto: lato rosso' })).toBeVisible()

    await page.getByRole('link', { name: 'Guarda la partita' }).click()
    await expect(page.getByTestId('home-points')).toHaveText('7')
    await page.goBack()
    await page.getByRole('button', { name: 'Lascia il posto' }).click()
    await expect(page.getByRole('heading', { name: 'Prendi posto' })).toBeVisible()
  })

  test('an old code asks to scan the QR code again', async ({ page }) => {
    await mockGuestIdentity(page)
    await page.goto(`${URLS.player}/table/${DEMO.tableCode}?join=old`)

    await page.getByLabel('Nome in partita').fill('Tester')
    await page.getByRole('button', { name: 'Lato blu' }).click()

    await expect(page.getByRole('alert')).toContainText('Inquadra di nuovo il QR')
    await expect(page.getByRole('link', { name: 'Inquadra il QR' })).toBeVisible()
  })
})
