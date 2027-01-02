import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { MatchEventEnvelope, SimulatorTable } from '@domain/simulator'
import type {
  Tournament,
  TournamentMatch,
  TournamentRepository,
} from '@domain/tournament/TournamentRepository'
import type { ConsoleDependencies } from '../composition-root'
import { ConsoleDependenciesContext } from '../dependencies'
import { SimulatorView } from './SimulatorView'
import { ThemeProvider } from '@ui'

const simulatorTable: SimulatorTable = {
  table: {
    id: 'table-1',
    venueId: 'venue-1',
    name: 'Tavolo Demo',
    code: 'DEMO01',
    gameTypeId: 'game-1',
    status: 'FREE',
  },
  venue: {
    id: 'venue-1',
    name: 'Arena Demo',
    city: 'Roma',
    type: 'PUBLIC',
    address: 'Via Roma 1',
    organizationId: 'organization-1',
  },
  gameType: {
    id: 'game-1',
    name: 'Foosball',
    mode: 'INDIVIDUAL',
    participantsPerSide: 1,
    pointsToWin: 5,
  },
}

const secondTable: SimulatorTable = {
  ...simulatorTable,
  table: { ...simulatorTable.table, id: 'table-2', name: 'Tavolo Due', code: 'DEMO02' },
}

const tournament: Tournament = {
  id: 'tournament-1',
  organizationId: 'organization-1',
  venueIds: ['venue-1', 'venue-2'],
  gameTypeId: 'game-1',
  name: 'Coppa Demo',
  status: 'IN_PROGRESS',
  format: { type: 'ROUND_ROBIN', legs: 1 },
  scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
  participantKind: 'PLAYER',
  squadSize: 1,
  minParticipants: 2,
  registeredCount: 2,
  createdAt: '2026-12-02T09:00:00.000Z',
}

const tournamentMatch: TournamentMatch = {
  id: 'tournament-match-1',
  tournamentId: 'tournament-1',
  round: 1,
  slot: 0,
  status: 'READY',
  sides: [
    { side: 'RED', participantId: 'player-red', displayName: 'Rosso' },
    { side: 'BLUE', participantId: 'player-blue', displayName: 'Blu' },
  ],
  table: { venueId: 'venue-1', tableId: 'table-1' },
}

const startedEvent: MatchEventEnvelope = {
  eventId: 'event-1',
  tenantId: 'organization-1',
  venueId: 'venue-1',
  tableId: 'table-1',
  matchId: 'match-1',
  seq: 1,
  type: 'MatchStarted',
  occurredAt: '2026-12-02T10:00:00.000Z',
  source: 'EMULATED',
  payload: { tournamentMatchId: 'tournament-match-1' },
}

function endedEvent(reason: 'SCORE_REACHED' | 'CANCELLED'): MatchEventEnvelope {
  return {
    ...startedEvent,
    eventId: 'event-2',
    seq: 2,
    type: 'MatchEnded',
    payload: { reason },
  }
}

function renderSimulator({
  tables = [simulatorTable],
  tournaments = [tournament],
  matches = [tournamentMatch],
}: {
  tables?: readonly SimulatorTable[]
  tournaments?: readonly Tournament[]
  matches?: readonly TournamentMatch[]
} = {}) {
  const startMatch = vi.fn().mockResolvedValue(startedEvent)
  const simulator = {
    connect: vi.fn(),
    listVenues: vi.fn().mockResolvedValue([simulatorTable.venue]),
    listTables: vi.fn().mockResolvedValue(tables),
    startMatch,
    scoreGoal: vi.fn(),
    endMatch: vi.fn(),
    subscribeAcks: vi.fn(),
    subscribeConnectionState: vi.fn(() => () => undefined),
  }
  const repository: TournamentRepository = {
    listTournaments: vi.fn().mockResolvedValue(tournaments),
    getTournament: vi.fn(),
    listRegistrations: vi.fn(),
    listMatches: vi.fn().mockResolvedValue(matches),
    getMatch: vi.fn(),
    getStandings: vi.fn(),
    createTournament: vi.fn(),
    updateTournament: vi.fn(),
    deleteTournament: vi.fn(),
    publishTournament: vi.fn(),
    startTournament: vi.fn(),
    cancelTournament: vi.fn(),
    registerParticipant: vi.fn(),
    updateRegistrationSeed: vi.fn(),
    withdrawRegistration: vi.fn(),
    setMatchResult: vi.fn(),
    putMatchOnTable: vi.fn(),
    freeMatchTable: vi.fn(),
    listRejectedResults: vi.fn(),
  }
  const dependencies = { simulator, tournaments: repository } as unknown as ConsoleDependencies
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })

  render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <ConsoleDependenciesContext.Provider value={dependencies}>
          <MemoryRouter><SimulatorView /></MemoryRouter>
        </ConsoleDependenciesContext.Provider>
      </ThemeProvider>
    </QueryClientProvider>,
  )
  return { startMatch, simulator, repository, queryClient }
}

async function chooseReadyMatch() {
  await screen.findByRole('option', { name: 'Turno 1 · Rosso vs Blu · Tavolo Demo' })
  fireEvent.change(screen.getByLabelText('Partita pronta'), {
    target: { value: 'tournament-match-1' },
  })
}

function expectNoChosenMatch() {
  expect(screen.getByLabelText('Partita pronta')).toHaveValue('')
  expect(screen.getByLabelText('ID giocatore, lato rosso (opzionale)')).toHaveValue('')
  expect(screen.getByLabelText('ID giocatore, lato blu (opzionale)')).toHaveValue('')
}

function tableCard(name: string): HTMLElement {
  const card = screen.getByText(name).closest('.border-t')
  if (!(card instanceof HTMLElement)) throw new Error(`Table card ${name} was not found`)
  return card
}

describe('SimulatorView tournament match wiring', () => {
  it('lists the ready matches on the tables of the venue and starts one on its table', async () => {
    const { startMatch, repository } = renderSimulator()

    await screen.findByRole('option', { name: 'Turno 1 · Rosso vs Blu · Tavolo Demo' })
    expect(repository.listMatches).toHaveBeenCalledWith('tournament-1', {
      status: 'READY',
      venueId: 'venue-1',
      limit: 500,
    })
    fireEvent.change(screen.getByLabelText('Partita pronta'), {
      target: { value: 'tournament-match-1' },
    })
    fireEvent.click(await screen.findByRole('button', { name: 'Avvia partita' }))

    expect(startMatch).toHaveBeenCalledWith(
      simulatorTable,
      {
        RED: { participantId: 'player-red', displayName: 'Rosso' },
        BLUE: { participantId: 'player-blue', displayName: 'Blu' },
      },
      { tournamentMatchId: 'tournament-match-1' },
    )
  })

  it('starts a tournament match only at the table chosen for it', async () => {
    const { startMatch } = renderSimulator({
      tables: [simulatorTable, secondTable],
      matches: [{ ...tournamentMatch, table: { venueId: 'venue-1', tableId: 'table-2' } }],
    })

    await screen.findByRole('option', { name: 'Turno 1 · Rosso vs Blu · Tavolo Due' })
    fireEvent.change(screen.getByLabelText('Partita pronta'), {
      target: { value: 'tournament-match-1' },
    })

    const otherTable = tableCard('Tavolo Demo')
    expect(within(otherTable).getByRole('button', { name: 'Avvia partita' })).toBeDisabled()
    expect(within(otherTable).getByText('La partita scelta si gioca su Tavolo Due.'))
      .toBeInTheDocument()
    const chosenTable = tableCard('Tavolo Due')
    expect(within(chosenTable).getByRole('button', { name: 'Avvia partita' })).toBeEnabled()

    fireEvent.click(within(chosenTable).getByRole('button', { name: 'Avvia partita' }))
    expect(startMatch).toHaveBeenCalledWith(
      secondTable,
      expect.anything(),
      { tournamentMatchId: 'tournament-match-1' },
    )
  })

  it('asks to put a match without a table on a table first', async () => {
    const { startMatch } = renderSimulator({
      matches: [{ ...tournamentMatch, table: undefined }],
    })

    await screen.findByRole('option', { name: 'Turno 1 · Rosso vs Blu · senza tavolo' })
    fireEvent.change(screen.getByLabelText('Partita pronta'), {
      target: { value: 'tournament-match-1' },
    })

    expect(await screen.findByText(/Questa partita non è su un tavolo/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'pagina dei tornei' }))
      .toHaveAttribute('href', '/tournaments')
    const button = await screen.findByRole('button', { name: 'Avvia partita' })
    expect(button).toBeDisabled()
    fireEvent.click(button)
    expect(startMatch).not.toHaveBeenCalled()
  })

  it('says when no ready match is on a table of the venue', async () => {
    renderSimulator({ matches: [] })

    expect(await screen.findByText(/Nessuna partita pronta sui tavoli di questo locale/))
      .toBeInTheDocument()
    expect(screen.getByLabelText('Partita pronta')).toBeDisabled()
  })

  it('blocks the tables of a venue outside the tournament venues', async () => {
    renderSimulator({
      tournaments: [{ ...tournament, venueIds: ['venue-2'] }],
      matches: [],
    })

    expect(await screen.findByText('Tavolo non compatibile con il gioco o il locale del torneo.'))
      .toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Avvia partita' })).toBeDisabled()
  })

  it('lets any venue of the organization host a tournament with no venues', async () => {
    renderSimulator({
      tournaments: [{ ...tournament, venueIds: [] }],
      matches: [],
    })

    expect(await screen.findByRole('button', { name: 'Avvia partita' })).toBeEnabled()
    expect(screen.queryByText('Tavolo non compatibile con il gioco o il locale del torneo.'))
      .not.toBeInTheDocument()
  })

  it('forgets the chosen match and its players when it leaves the ready list', async () => {
    const { repository, queryClient } = renderSimulator()
    await chooseReadyMatch()
    expect(screen.getByLabelText('ID giocatore, lato rosso (opzionale)')).toHaveValue('player-red')

    vi.mocked(repository.listMatches).mockResolvedValue([])
    await act(() => queryClient.invalidateQueries({ queryKey: ['tournament', 'tournament-1', 'ready-matches'] }))

    await waitFor(expectNoChosenMatch)
  })

  it('forgets the chosen match and reloads the ready matches once its match is played', async () => {
    const { simulator, repository } = renderSimulator()
    simulator.scoreGoal.mockResolvedValue([{ ...startedEvent, type: 'GoalScored' }, endedEvent('SCORE_REACHED')])
    await chooseReadyMatch()
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Avvia partita' })))

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Gol rosso' })))

    expectNoChosenMatch()
    await waitFor(() => expect(repository.listMatches).toHaveBeenCalledTimes(2))
  })

  it('keeps the chosen match when its match is cancelled', async () => {
    const { simulator, repository } = renderSimulator()
    simulator.endMatch.mockResolvedValue(endedEvent('CANCELLED'))
    await chooseReadyMatch()
    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Avvia partita' })))

    await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Annulla partita' })))

    expect(screen.getByLabelText('Partita pronta')).toHaveValue('tournament-match-1')
    expect(repository.listMatches).toHaveBeenCalledTimes(1)
  })
})
