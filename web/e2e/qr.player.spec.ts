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

    await page.getByLabel('Codice tavolo').fill(DEMO.tableCode)
    await page.getByRole('button', { name: 'Cerca tavolo' }).click()

    await expect(page).toHaveURL(new RegExp(`#/table/${DEMO.tableCode}$`))
    await expect(page.getByRole('heading', { name: 'Arena Demo' })).toBeVisible()
  })

  test('a code with the wrong capital letters is not a table, as in the catalog', async ({ page }) => {
    await page.goto(`${URLS.player}/table/Demo-t2`)

    await expect(page.getByRole('alert')).toHaveText('Impossibile trovare il tavolo.', { timeout: 15_000 })
  })

  test('the camera reads the QR code of the kiosk without a detector in the browser', async ({ page }) => {
    await page.goto(`${URLS.kiosk}/live?tableId=${DEMO.tableId}`)
    const qr = page.locator('svg').filter({ has: page.locator('title', { hasText: 'QR code del tavolo Tavolo Demo' }) })
    const svg = await qr.evaluate((element) => new XMLSerializer().serializeToString(element))

    // A camera that looks at that QR code, in a browser that cannot read it by itself, as Safari on iPhone.
    await page.addInitScript((markup) => {
      Reflect.deleteProperty(window, 'BarcodeDetector')
      navigator.mediaDevices.getUserMedia = async () => {
        const canvas = Object.assign(document.createElement('canvas'), { width: 640, height: 480 })
        const context = canvas.getContext('2d')!
        const image = new Image()
        image.src = `data:image/svg+xml,${encodeURIComponent(markup)}`
        await image.decode()
        setInterval(() => {
          context.fillStyle = 'white'
          context.fillRect(0, 0, 640, 480)
          context.drawImage(image, 170, 90, 300, 300)
        }, 50)
        return canvas.captureStream(20)
      }
    }, svg)
    await page.goto(`${URLS.player}/scan-table`)
    await page.getByRole('button', { name: 'Scansiona QR del tavolo' }).click()

    // That QR code has the join code: the table opens at once, with its seats.
    await expect(page).toHaveURL(new RegExp(`#/table/${DEMO.tableCode}\\?join=DEMO$`))
    await expect(page.getByRole('heading', { name: 'Prendi posto' })).toBeVisible()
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
    await page.getByRole('button', { name: 'Continua come ospite' }).click()

    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()
    await page.getByRole('listitem').filter({ hasText: 'Tavolo 2' }).getByRole('link', { name: 'Dettagli' }).click()
    await expect(page).toHaveURL(/#\/table\/demo-t2$/)
    await expect(page.getByText('Tavolo 2 · Calciobalilla')).toBeVisible()
  })

  test('a guest who watches a match goes back to the lobby still signed in', async ({ page }) => {
    await mockGuestIdentity(page)
    await page.goto(`${URLS.player}/`)
    await page.getByLabel('Nickname').fill('Tester')
    await page.getByRole('button', { name: 'Continua come ospite' }).click()

    await page.getByRole('listitem').filter({ hasText: 'Tavolo 2' }).getByRole('link', { name: 'Dettagli' }).click()
    await page.getByRole('link', { name: 'Torna alla lobby' }).click()
    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()

    await page.getByRole('link', { name: 'Apri partita' }).click()
    await expect(page.getByTestId('home-points')).toHaveText('7')
    await page.getByRole('link', { name: 'Torna alla lobby' }).click()
    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()

    // The entry page does not ask again for a nickname to who has a session.
    await page.goto(`${URLS.player}/`)
    await expect(page.getByRole('heading', { name: 'Ciao, Tester' })).toBeVisible()
  })
})
