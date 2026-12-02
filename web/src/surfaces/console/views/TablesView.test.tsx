import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { TablesView } from './TablesView'

const mocks = vi.hoisted(() => ({
  listVenues: vi.fn(),
  listTables: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    catalog: {
      listVenues: mocks.listVenues,
      listTables: mocks.listTables,
    },
  }),
}))

describe('TablesView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.listVenues.mockResolvedValue([
      { id: 'venue-1', name: 'Locale Uno', city: 'Milano', type: 'PUBLIC' },
      { id: 'venue-2', name: 'Locale Due', city: 'Roma', type: 'PRIVATE' },
    ])
    mocks.listTables.mockImplementation(async (venueId: string) => [{
      id: `table-${venueId}`,
      venueId,
      name: `Tavolo ${venueId}`,
      code: `CODE-${venueId}`,
      gameTypeId: 'game-type-id',
      status: 'FREE',
    }])
  })

  it('lists tables from the real Catalog dependency across all venues', async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    render(
      <QueryClientProvider client={queryClient}>
        <ThemeProvider>
          <MemoryRouter>
            <TablesView />
          </MemoryRouter>
        </ThemeProvider>
      </QueryClientProvider>,
    )

    expect(await screen.findByText('Tavolo venue-1')).toBeInTheDocument()
    expect(screen.getByText('Tavolo venue-2')).toBeInTheDocument()
    expect(mocks.listTables).toHaveBeenCalledTimes(2)
    expect(screen.getByText('Locale Due')).toBeInTheDocument()
  })
})
