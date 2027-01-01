import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { GameTypesView } from './GameTypesView'

const mocks = vi.hoisted(() => ({
  listGameTypes: vi.fn(),
  listVenues: vi.fn(),
  listTables: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    catalog: {
      listGameTypes: mocks.listGameTypes,
      listVenues: mocks.listVenues,
      listTables: mocks.listTables,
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
          <GameTypesView />
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('GameTypesView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    mocks.listVenues.mockResolvedValue([])
    mocks.listTables.mockResolvedValue([])
  })

  it('counts the tables and the venues where each game type is installed', async () => {
    mocks.listGameTypes.mockResolvedValue([
      { id: 'foosball', name: 'Calcio balilla', mode: 'TEAM', participantsPerSide: 2, pointsToWin: 10 },
      { id: 'foosball-single', name: 'Calcio balilla uno contro uno', mode: 'INDIVIDUAL', participantsPerSide: 1, pointsToWin: 7 },
    ])
    mocks.listVenues.mockResolvedValue([
      { id: 'venue-1', name: 'Uno', city: 'Milano', type: 'PUBLIC' },
      { id: 'venue-2', name: 'Due', city: 'Roma', type: 'PUBLIC' },
    ])
    mocks.listTables.mockImplementation(async (venueId: string) => [
      { id: `${venueId}-t1`, venueId, name: 'T1', code: 'A1', gameTypeId: 'foosball', status: 'FREE' },
    ])

    renderView()

    expect(await screen.findByText('2 in 2 locali')).toBeInTheDocument()
    expect(screen.getByText('Nessuno')).toBeInTheDocument()
  })

  it('shows loading and then Catalog game type details', async () => {
    let resolveGameTypes!: (gameTypes: {
      id: string
      name: string
      mode: 'TEAM'
      participantsPerSide: number
      pointsToWin: number
    }[]) => void
    mocks.listGameTypes.mockReturnValue(new Promise((resolve) => {
      resolveGameTypes = resolve
    }))

    renderView()

    expect(screen.getByText('Caricamento tipi di gioco…'))
      .toBeInTheDocument()
    resolveGameTypes([{
      id: 'game-type-1',
      name: 'Calcio balilla',
      mode: 'TEAM',
      participantsPerSide: 2,
      pointsToWin: 5,
    }])

    expect(await screen.findByRole('heading', { name: 'Calcio balilla' }))
      .toBeInTheDocument()
    expect(screen.getByText('Squadre')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
    expect(screen.getByText('5')).toBeInTheDocument()
  })

  it('shows an explicit empty state', async () => {
    mocks.listGameTypes.mockResolvedValue([])

    renderView()

    expect(await screen.findByText('Nessun tipo di gioco disponibile.'))
      .toBeInTheDocument()
  })

  it('shows API errors and lets the user retry', async () => {
    mocks.listGameTypes
      .mockRejectedValueOnce(new Error('Catalog unavailable'))
      .mockResolvedValueOnce([{
        id: 'game-type-1',
        name: 'Calcio balilla',
        mode: 'INDIVIDUAL',
        participantsPerSide: 1,
        pointsToWin: 5,
      }])

    renderView()

    expect(await screen.findByText('Catalog unavailable')).toBeInTheDocument()
    screen.getByRole('button', { name: 'Riprova' }).click()
    expect(await screen.findByRole('heading', { name: 'Calcio balilla' }))
      .toBeInTheDocument()
  })
})
