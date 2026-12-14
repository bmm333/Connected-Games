import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { VenuesView } from './VenuesView'

const mocks = vi.hoisted(() => ({
  listVenues: vi.fn(),
  getVenue: vi.fn(),
  listTables: vi.fn(),
  listGameTypes: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    catalog: {
      listVenues: mocks.listVenues,
      getVenue: mocks.getVenue,
      listTables: mocks.listTables,
      listGameTypes: mocks.listGameTypes,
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
    mocks.listTables.mockResolvedValue([])
    mocks.listGameTypes.mockResolvedValue([
      { id: 'foosball', name: 'Calcio balilla', mode: 'TEAM', participantsPerSide: 2, pointsToWin: 10 },
    ])
  })

  it('lists the tables of the selected venue with game type and status', async () => {
    mocks.listTables.mockResolvedValue([
      { id: 't1', venueId: 'venue-1', name: 'Tavolo 1', code: 'MI-01', gameTypeId: 'foosball', status: 'FREE' },
      { id: 't2', venueId: 'venue-1', name: 'Tavolo 2', code: 'MI-02', gameTypeId: 'foosball', status: 'OCCUPIED' },
    ])

    renderView()

    expect(await screen.findByText('Tavolo 2')).toBeInTheDocument()
    expect(screen.getByText('2 tavoli · 1 liberi')).toBeInTheDocument()
    expect(screen.getByText('Occupato')).toBeInTheDocument()
    expect(await screen.findAllByText(/Calcio balilla/)).toHaveLength(2)
    expect(mocks.listTables).toHaveBeenCalledWith('venue-1')
  })

  it('filters the venue list by name or city', async () => {
    renderView()

    fireEvent.change(await screen.findByLabelText('Cerca locale'), { target: { value: 'roma' } })

    expect(screen.queryByRole('button', { name: /Locale Uno/ })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Locale Due/ })).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Cerca locale'), { target: { value: 'napoli' } })
    expect(screen.getByText('Nessun locale corrisponde alla ricerca.')).toBeInTheDocument()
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
