import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { GameTypesView } from './GameTypesView'

const mocks = vi.hoisted(() => ({
  listGameTypes: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    catalog: { listGameTypes: mocks.listGameTypes },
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
