import { MemoryRouter, useLocation } from 'react-router'
import type { QrScannerRepository } from '@domain/qr/QrScannerRepository'
import { renderWithProviders, screen, waitFor } from '../../../../test/test-utils'
import { QrPage } from './QrPage'

function createScanner(
  scan: QrScannerRepository['scan'],
): QrScannerRepository {
  return {
    isAvailable: vi.fn().mockResolvedValue(true),
    scan,
    stop: vi.fn().mockResolvedValue(undefined),
  }
}

function renderPage(
  scanner: QrScannerRepository,
  surface: 'player' | 'kiosk' = 'kiosk',
) {
  function LocationProbe() {
    return <span data-testid="location">{useLocation().pathname}</span>
  }

  const createGuestSession = vi.fn().mockResolvedValue({
    id: 'guest-session-id',
    kind: 'guest',
    playerId: 'guest-player-id',
    token: { accessToken: 'token' },
    surface: 'player',
    createdAt: '2026-10-25T00:00:00.000Z',
  })
  const pairDevice = vi.fn().mockResolvedValue({
    id: 'device-session-id',
    kind: 'device',
    token: { accessToken: 'token' },
    surface: 'kiosk',
    createdAt: '2026-10-25T00:00:00.000Z',
  })

  const result = renderWithProviders(
    <MemoryRouter>
      <>
        <QrPage
          surface={surface}
          scanner={scanner}
          createGuestSession={createGuestSession}
          pairDevice={pairDevice}
          destination="/dashboard"
        />
        <LocationProbe />
      </>
    </MemoryRouter>,
  )
  return { ...result, createGuestSession, pairDevice }
}

describe('QrPage', () => {
  it('pairs a Kiosk with a scanned code and redirects to the destination', async () => {
    const scanner = createScanner(vi.fn().mockResolvedValue('scanned-code'))
    const { user, pairDevice } = renderPage(scanner)

    await user.click(await screen.findByRole('button', { name: /inquadra/i }))

    await waitFor(() => {
      expect(screen.getByDisplayValue('scanned-code')).toBeInTheDocument()
    })
    await user.click(screen.getByRole('button', { name: 'Associa dispositivo' }))

    await waitFor(() => {
      expect(screen.getByTestId('location')).toHaveTextContent('/dashboard')
    })
    expect(pairDevice).toHaveBeenCalledWith('scanned-code')
  })

  it('shows a scanner error and keeps the manual fallback available', async () => {
    const scanner = createScanner(
      vi.fn().mockRejectedValue(new Error('Camera permission denied')),
    )
    const { user } = renderPage(scanner)

    await user.click(await screen.findByRole('button', { name: /inquadra/i }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Camera permission denied',
    )
    expect(screen.getByPlaceholderText('Inserisci il codice')).toBeInTheDocument()
  })

  it('creates a guest session from a nickname instead of pairing Player as a device', async () => {
    const scanner = createScanner(vi.fn())
    const { user, createGuestSession, pairDevice } = renderPage(scanner, 'player')

    await user.type(screen.getByLabelText('Nickname'), 'Guest Player')
    await user.click(screen.getByRole('button', { name: 'Continua come ospite' }))

    await waitFor(() => {
      expect(createGuestSession).toHaveBeenCalledWith('Guest Player')
      expect(screen.getByTestId('location')).toHaveTextContent('/dashboard')
    })
    expect(pairDevice).not.toHaveBeenCalled()
  })

  it('links the Player guest page to the separate account login page', () => {
    renderPage(createScanner(vi.fn()), 'player')

    expect(screen.getByRole('link', { name: 'Accedi' }))
      .toHaveAttribute('href', '/login')
  })
})
