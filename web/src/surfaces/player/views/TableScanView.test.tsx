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
  return <span data-testid="location">{useLocation().pathname}</span>
}

describe('TableScanView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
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
