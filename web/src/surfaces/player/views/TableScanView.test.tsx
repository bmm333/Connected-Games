import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter, useLocation } from 'react-router'
import { renderWithProviders, screen, waitFor } from '../../../test/test-utils'
import { TableScanView } from './TableScanView'

const mocks = vi.hoisted(() => ({
  scan: vi.fn(),
  stop: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: {
      scanner: {
        isAvailable: vi.fn().mockResolvedValue(true),
        scan: mocks.scan,
        stop: mocks.stop,
      },
    },
  }),
}))

function LocationProbe() {
  const { pathname, search } = useLocation()
  return <span data-testid="location">{pathname + search}</span>
}

describe('TableScanView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('takes the code out of the link in the QR code of the kiosk', async () => {
    mocks.scan.mockResolvedValue('https://play.example.test/#/table/belvedere-t1')
    const { user } = renderWithProviders(<MemoryRouter><TableScanView /></MemoryRouter>)

    await user.click(await screen.findByRole('button', { name: 'Scansiona QR del tavolo' }))

    expect(await screen.findByDisplayValue('belvedere-t1')).toBeInTheDocument()
  })

  it('opens the table at once when the QR code has a join code, which soon expires', async () => {
    mocks.scan.mockResolvedValue('https://play.example.test/#/table/belvedere-t1?join=abc')
    const { user } = renderWithProviders(<MemoryRouter><TableScanView /><LocationProbe /></MemoryRouter>)

    await user.click(await screen.findByRole('button', { name: 'Scansiona QR del tavolo' }))

    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent('/table/belvedere-t1?join=abc'))
  })

  it('does not let the phone change the letters of a typed code', () => {
    renderWithProviders(<MemoryRouter><TableScanView /></MemoryRouter>)

    const input = screen.getByLabelText('Codice tavolo')
    expect(input).toHaveAttribute('autocapitalize', 'none')
    expect(input).toHaveAttribute('autocorrect', 'off')
    expect(input).toHaveAttribute('spellcheck', 'false')
  })

  it('scans a table code and navigates to the separate Catalog lookup route', async () => {
    mocks.scan.mockResolvedValue('DEMO01')
    const { user } = renderWithProviders(
      <MemoryRouter>
        <>
          <TableScanView />
          <LocationProbe />
        </>
      </MemoryRouter>,
    )

    await user.click(await screen.findByRole('button', { name: 'Scansiona QR del tavolo' }))
    await waitFor(() => {
      expect(screen.getByDisplayValue('DEMO01')).toBeInTheDocument()
    })
    await user.click(screen.getByRole('button', { name: 'Cerca tavolo' }))

    expect(await screen.findByTestId('location'))
      .toHaveTextContent('/table/DEMO01')
  })
})
