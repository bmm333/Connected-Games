import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { VenuesView } from './VenuesView'

const mocks = vi.hoisted(() => ({
  listVenues: vi.fn(),
  getVenue: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    catalog: {
      listVenues: mocks.listVenues,
      getVenue: mocks.getVenue,
    },
  }),
}))

function renderView() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <MemoryRouter>
          <VenuesView />
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('VenuesView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.listVenues.mockResolvedValue([
      { id: 'venue-1', name: 'Locale Uno', city: 'Milano', type: 'PUBLIC' },
      { id: 'venue-2', name: 'Locale Due', city: 'Roma', type: 'PRIVATE' },
    ])
    mocks.getVenue.mockImplementation(async (venueId: string) => ({
      id: venueId,
      name: venueId === 'venue-1' ? 'Locale Uno' : 'Locale Due',
      city: venueId === 'venue-1' ? 'Milano' : 'Roma',
      type: venueId === 'venue-1' ? 'PUBLIC' : 'PRIVATE',
      address: 'Via Roma 1',
      organizationId: 'organization-1',
    }))
  })

  it('loads venue details from Catalog and lets the user select another venue', async () => {
    renderView()

    expect(await screen.findByText('Via Roma 1')).toBeInTheDocument()
    expect(mocks.getVenue).toHaveBeenCalledWith('venue-1')

    fireEvent.click(screen.getByRole('button', { name: /Locale Due/ }))

    expect(await screen.findByRole('heading', { name: 'Locale Due' }))
      .toBeInTheDocument()
    expect(mocks.getVenue).toHaveBeenCalledWith('venue-2')
  })

  it('shows an explicit empty state when Catalog has no venues', async () => {
    mocks.listVenues.mockResolvedValue([])

    renderView()

    expect(await screen.findByText('Nessun locale disponibile.'))
      .toBeInTheDocument()
    expect(mocks.getVenue).not.toHaveBeenCalled()
  })
})
