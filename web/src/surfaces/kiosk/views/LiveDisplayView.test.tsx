import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { Match, MatchSseClient, MatchStreamStatus } from '@domain/simulator'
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

function createStream() {
  let updateMatch: ((value: Match) => void) | undefined
  let updateStatus: ((status: MatchStreamStatus) => void) | undefined
  const matches: MatchSseClient = {
    subscribe: vi.fn((
      _tableId: string,
      onMatch: (value: Match) => void,
      onStatus: (status: MatchStreamStatus) => void,
    ) => {
      updateMatch = onMatch
      updateStatus = onStatus
      onStatus('connecting')
      return vi.fn()
    }),
  }
  return {
    matches,
    emitMatch(value: Match) {
      act(() => updateMatch?.(value))
    },
    emitStatus(status: MatchStreamStatus) {
      act(() => updateStatus?.(status))
    },
  }
}

function renderLiveDisplay(
  matches: MatchSseClient,
  initialEntry = `/?tableId=${tableId}`,
) {
  return render(
    <QueryClientProvider client={new QueryClient()}><ThemeProvider>
      <MemoryRouter initialEntries={[initialEntry]}>
        <Routes>
          <Route path="/" element={<LiveDisplayView matches={matches} />} />
        </Routes>
      </MemoryRouter>
    </ThemeProvider></QueryClientProvider>,
  )
}

describe('LiveDisplayView', () => {
  it('subscribes to the table stream and displays the full match state', () => {
    const stream = createStream()

    renderLiveDisplay(stream.matches)

    expect(screen.getByRole('status')).toHaveTextContent('Caricamento partita')
    expect(stream.matches.subscribe).toHaveBeenCalledWith(
      tableId,
      expect.any(Function),
      expect.any(Function),
    )
    stream.emitStatus('connected')
    stream.emitMatch(match)

    expect(screen.getByText('Rossi')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
    expect(screen.getByText('In diretta')).toBeInTheDocument()
  })

  it('shows a match that starts after the board is open', () => {
    const stream = createStream()

    renderLiveDisplay(stream.matches)
    stream.emitStatus('connected')

    expect(screen.getByText('Nessuna partita attiva per questo tavolo.')).toBeInTheDocument()
    expect(screen.getByText('In attesa')).toBeInTheDocument()

    stream.emitMatch(match)

    expect(screen.getByText('Rossi')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
  })

  it('shows the next match on the same table without resubscribing', () => {
    const stream = createStream()
    const nextMatch: Match = {
      ...match,
      id: `${tableId}-next`,
      status: 'IN_PROGRESS',
      sides: [
        { side: 'RED', displayName: 'Verdi', score: 0 },
        { side: 'BLUE', displayName: 'Neri', score: 0 },
      ],
    }

    renderLiveDisplay(stream.matches)
    stream.emitStatus('connected')
    stream.emitMatch({
      ...match,
      status: 'COMPLETED',
    })
    stream.emitMatch(nextMatch)

    expect(screen.getByText('Verdi')).toBeInTheDocument()
    expect(screen.getByText('Neri')).toBeInTheDocument()
    expect(screen.getByText('In diretta')).toBeInTheDocument()
    expect(stream.matches.subscribe).toHaveBeenCalledTimes(1)
  })

  it('says who scored each goal and the score after it', () => {
    const stream = createStream()

    renderLiveDisplay(stream.matches)
    stream.emitStatus('connected')
    stream.emitMatch(match)
    stream.emitMatch({ ...match, sides: [match.sides[0], { ...match.sides[1], score: 2 }] })

    expect(screen.getByText('Gol di Blu')).toBeInTheDocument()
    expect(screen.getByText('2–2')).toBeInTheDocument()
  })

  it('preserves the last state while reconnecting and accepts the refreshed full state', () => {
    const stream = createStream()
    const refreshedMatch: Match = {
      ...match,
      sides: [{ ...match.sides[0], score: 4 }, match.sides[1]],
    }

    renderLiveDisplay(stream.matches)
    stream.emitStatus('connected')
    stream.emitMatch(match)
    stream.emitStatus('retrying')

    expect(screen.getByText('Riconnessione…')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()

    stream.emitStatus('connected')
    stream.emitMatch(refreshedMatch)

    expect(screen.getByText('4')).toBeInTheDocument()
  })

  it('shows an explicit stream error without crashing', () => {
    const stream = createStream()

    renderLiveDisplay(stream.matches)
    stream.emitStatus('error')

    expect(screen.getByRole('alert')).toHaveTextContent('Impossibile connettersi al flusso live')
    expect(screen.getByText('Errore live')).toBeInTheDocument()
  })

  it('shows an empty state when no table is selected', () => {
    const stream = createStream()

    renderLiveDisplay(stream.matches, '/')

    expect(screen.getByText(/Nessun tavolo|tableId/)).toBeInTheDocument()
    expect(stream.matches.subscribe).not.toHaveBeenCalled()
  })
})
