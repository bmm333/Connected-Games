import { act, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type {
  Match,
  MatchMqttClient,
  MatchRestClient,
  MatchStreamStatus,
} from '@domain/simulator'
import { ThemeProvider } from '@ui'
import { LiveDisplayView } from './LiveDisplayView'

const tableId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const match: Match = {
  id: tableId,
  tableId,
  venueId: tableId,
  gameTypeId: tableId,
  status: 'IN_PROGRESS',
  mode: 'INDIVIDUAL',
  pointsToWin: 5,
  sides: [
    { side: 'RED', displayName: 'Rossi', score: 2 },
    { side: 'BLUE', displayName: 'Blu', score: 1 },
  ],
  startedAt: '2026-11-25T18:00:00.000Z',
}

function renderLiveDisplay(
  matches: MatchRestClient,
  matchDisplay: MatchMqttClient,
  initialEntry = `/?tableId=${tableId}`,
) {
  return render(
    <ThemeProvider>
      <MemoryRouter initialEntries={[initialEntry]}>
        <Routes>
          <Route path="/" element={<LiveDisplayView matches={matches} matchDisplay={matchDisplay} />} />
        </Routes>
      </MemoryRouter>
    </ThemeProvider>,
  )
}

describe('LiveDisplayView', () => {
  it('shows loading while it requests the current-match snapshot', async () => {
    let resolveSnapshot: ((value: Match | undefined) => void) | undefined
    const snapshot = new Promise<Match | undefined>((resolve) => {
      resolveSnapshot = resolve
    })
    const matches: MatchRestClient = {
      getCurrentMatch: vi.fn(() => snapshot),
      getMatch: vi.fn(),
      getMatchTimeline: vi.fn(),
    }
    const matchDisplay: MatchMqttClient = {
      subscribe: vi.fn(() => vi.fn()),
    }

    renderLiveDisplay(matches, matchDisplay)

    expect(screen.getByRole('status')).toHaveTextContent('Caricamento partita')
    act(() => resolveSnapshot?.(match))
    expect(await screen.findByText('Rossi')).toBeInTheDocument()
  })

  it('loads the table snapshot and updates the score from the stream', async () => {
    let updateMatch: ((value: Match) => void) | undefined
    const matches: MatchRestClient = {
      getCurrentMatch: vi.fn().mockResolvedValue(match),
      getMatch: vi.fn().mockResolvedValue(match),
      getMatchTimeline: vi.fn().mockResolvedValue([]),
    }
    const matchDisplay: MatchMqttClient = {
      subscribe: vi.fn((
        _match: Match,
        onMatch: (value: Match) => void,
        onStatus: (status: MatchStreamStatus) => void,
      ) => {
        updateMatch = onMatch
        onStatus('connected')
        return vi.fn()
      }),
    }

    renderLiveDisplay(matches, matchDisplay)

    expect(await screen.findByText('Rossi')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
    expect(screen.getByText('LIVE')).toBeInTheDocument()
    act(() => {
      updateMatch?.({ ...match, sides: [{ ...match.sides[0], score: 3 }, match.sides[1]] })
    })
    await waitFor(() => expect(screen.getByText('3')).toBeInTheDocument())
    expect(matches.getCurrentMatch).toHaveBeenCalledWith(tableId)
  })

  it('shows an explicit disconnection and error state without crashing', async () => {
    const matches: MatchRestClient = {
      getCurrentMatch: vi.fn().mockRejectedValue(new Error('API unavailable')),
      getMatch: vi.fn(),
      getMatchTimeline: vi.fn(),
    }
    const matchDisplay: MatchMqttClient = {
      subscribe: vi.fn((
        _match: Match,
        _onMatch: (value: Match) => void,
        _onStatus: (status: MatchStreamStatus) => void,
      ) => vi.fn()),
    }

    renderLiveDisplay(matches, matchDisplay)

    expect(await screen.findByRole('alert')).toHaveTextContent('API unavailable')
    expect(screen.getByText('Errore snapshot')).toBeInTheDocument()
  })

  it('shows a reconnecting state while preserving the last snapshot', async () => {
    let updateStatus: ((status: MatchStreamStatus) => void) | undefined
    const refreshedMatch: Match = {
      ...match,
      sides: [{ ...match.sides[0], score: 4 }, match.sides[1]],
    }
    const matches: MatchRestClient = {
      getCurrentMatch: vi.fn()
        .mockResolvedValueOnce(match)
        .mockResolvedValueOnce(refreshedMatch),
      getMatch: vi.fn(),
      getMatchTimeline: vi.fn(),
    }
    const matchDisplay: MatchMqttClient = {
      subscribe: vi.fn((
        _match: Match,
        _onMatch: (value: Match) => void,
        onStatus: (status: MatchStreamStatus) => void,
      ) => {
        updateStatus = onStatus
        onStatus('connected')
        return vi.fn()
      }),
    }

    renderLiveDisplay(matches, matchDisplay)

    expect(await screen.findByText('Rossi')).toBeInTheDocument()
    act(() => updateStatus?.('retrying'))
    expect(screen.getByText('Riconnessione…')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
    act(() => updateStatus?.('connected'))
    expect(await screen.findByText('4')).toBeInTheDocument()
    expect(matches.getCurrentMatch).toHaveBeenCalledTimes(2)
  })

  it('shows an empty state when no table is selected', () => {
    const matches: MatchRestClient = {
      getCurrentMatch: vi.fn(),
      getMatch: vi.fn(),
      getMatchTimeline: vi.fn(),
    }
    const matchDisplay: MatchMqttClient = {
      subscribe: vi.fn(),
    }

    renderLiveDisplay(matches, matchDisplay, '/')

    expect(screen.getByText(/Nessun tavolo|tableId/)).toBeInTheDocument()
    expect(matches.getCurrentMatch).not.toHaveBeenCalled()
  })

  it('shows an empty state and does not subscribe when the table has no current match', async () => {
    const matches: MatchRestClient = {
      getCurrentMatch: vi.fn().mockResolvedValue(undefined),
      getMatch: vi.fn(),
      getMatchTimeline: vi.fn(),
    }
    const matchDisplay: MatchMqttClient = {
      subscribe: vi.fn(),
    }

    renderLiveDisplay(matches, matchDisplay)

    expect(await screen.findByText('Nessuna partita attiva per questo tavolo.')).toBeInTheDocument()
    expect(screen.getByText('In attesa')).toBeInTheDocument()
    expect(matchDisplay.subscribe).not.toHaveBeenCalled()
  })
})
