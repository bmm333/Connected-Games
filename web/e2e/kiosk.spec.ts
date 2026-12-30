import { DEMO, URLS, expect, test } from './support/fixtures'

test.describe('kiosk scoreboard', () => {
  test('shows the live match of the table given in the address', async ({ page }) => {
    await page.goto(`${URLS.kiosk}/live?tableId=${DEMO.tableId}`)

    await expect(page.getByText('Rossi', { exact: true })).toBeVisible()
    await expect(page.getByText('Gol di Rossi').first()).toBeVisible()
    await expect(page.getByRole('paragraph').filter({ hasText: /^Blu$/ })).toBeVisible()
    await expect(page.getByText('7', { exact: true })).toBeVisible()
    await expect(page.getByText('5', { exact: true })).toBeVisible()
  })

  test('shows the code and the QR code of the table, which point at the player surface', async ({ page }) => {
    await page.goto(`${URLS.kiosk}/live?tableId=${DEMO.tableId}`)

    await expect(page.getByText(DEMO.tableCode, { exact: true })).toBeVisible()
    const qr = page.locator('svg').filter({ has: page.locator('title', { hasText: 'QR code del tavolo Tavolo Demo' }) })
    await expect(qr).toBeVisible()
    await expect(page.getByRole('list', { name: 'Posti della prossima partita' }).getByText('Libero')).toHaveCount(2)
  })

  test('asks for a table when the address has none', async ({ page }) => {
    await page.goto(`${URLS.kiosk}/live`)

    await expect(page.getByText('Seleziona un tavolo aggiungendo')).toBeVisible()
  })
})
