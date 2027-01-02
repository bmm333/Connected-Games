import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import type { UserSession } from '@domain/console/auth/UserSession'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { ConsoleDependencies } from '../composition-root'
import { ConsoleDependenciesContext } from '../dependencies'
import { TournamentManagerView } from './TournamentManagerView'

const VENUES = [
  { id: 'venue-1', name: 'Bar Belvedere', city: 'Milano', type: 'PUBLIC' },
  { id: 'venue-2', name: 'Bar Centrale', city: 'Roma', type: 'PUBLIC' },
]

const TABLES = [
  { id: 'table-1', venueId: 'venue-1', name: 'Tavolo 1', code: 'MI-01', gameTypeId: 'game-type-1', status: 'FREE' },
  { id: 'table-2', venueId: 'venue-1', name: 'Biliardo 1', code: 'MI-02', gameTypeId: 'game-type-2', status: 'FREE' },
  { id: 'table-3', venueId: 'venue-2', name: 'Tavolo 3', code: 'RM-01', gameTypeId: 'game-type-1', status: 'FREE' },
]

function catalogMock() {
  return {
    listGameTypes: vi.fn().mockResolvedValue([{ id: 'game-type-1', name: 'Calcio balilla' }]),
    listVenues: vi.fn().mockResolvedValue(VENUES),
    listTables: vi.fn().mockImplementation(async (venueId: string) =>
      TABLES.filter((table) => table.venueId === venueId)),
  }
}

function testQueryClient() {
  return new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
}

function renderView(
  tournaments: TournamentRepository,
  {
    session,
    catalog = catalogMock(),
    queryClient = testQueryClient(),
  }: { session?: UserSession; catalog?: ReturnType<typeof catalogMock>; queryClient?: QueryClient } = {},
) {
  const dependencies = {
    tournaments,
    catalog,
    consoleAuth: { getCurrentSession: vi.fn().mockResolvedValue(session) },
  } as unknown as ConsoleDependencies

  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <ConsoleDependenciesContext.Provider value={dependencies}>
          <MemoryRouter>
            <TournamentManagerView />
          </MemoryRouter>
        </ConsoleDependenciesContext.Provider>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

describe('TournamentManagerView', () => {
  it('shows an explicit empty state when the API returns no tournaments', async () => {
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([]),
    })

    renderView(tournaments)

    expect(await screen.findByText('Nessun torneo visibile per questa sessione.'))
      .toBeInTheDocument()
    expect(tournaments.listTournaments).toHaveBeenCalledOnce()
  })

  it('loads tournament details and standings through the repository', async () => {
    const tournament = {
      id: 'tournament-1',
      organizationId: 'organization-1',
      venueIds: ['venue-1', 'venue-2'],
      gameTypeId: 'game-type-1',
      name: 'Coppa Demo',
      status: 'IN_PROGRESS' as const,
      format: {
        type: 'ROUND_ROBIN' as const,
        legs: 1,
      },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER' as const,
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 2,
      createdAt: '2026-12-01T10:00:00.000Z',
    }
    const bracketMatch = {
      id: 'bracket-match-1',
      tournamentId: 'tournament-1',
      round: 1,
      slot: 0,
      status: 'COMPLETED' as const,
      sides: [
        { side: 'RED' as const, displayName: 'Rosso' },
        { side: 'BLUE' as const, displayName: 'Blu' },
      ],
      result: {
        source: 'MATCH' as const,
        redScore: 5,
        blueScore: 3,
        venueId: 'venue-1',
        tableId: 'table-1',
        completedAt: '2026-12-01T10:00:00.000Z',
      },
    }
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([bracketMatch]),
      getMatch: vi.fn().mockResolvedValue(bracketMatch),
      getStandings: vi.fn().mockResolvedValue([{
        rank: 1,
        participantId: 'player-1',
        displayName: 'Giocatore Uno',
        played: 1,
        wins: 1,
        draws: 0,
        losses: 0,
        points: 3,
        scoreFor: 5,
        scoreAgainst: 2,
      }]),
    })

    renderView(tournaments)

    expect(await screen.findByRole('heading', { name: 'Coppa Demo' }))
      .toBeInTheDocument()
    expect(await screen.findByText('Locali: Bar Belvedere, Bar Centrale')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Classifica' }))

    expect(await screen.findByText('Giocatore Uno')).toBeInTheDocument()
    expect(tournaments.getTournament).toHaveBeenCalledWith('tournament-1')
    expect(tournaments.getStandings).toHaveBeenCalledWith('tournament-1')

    fireEvent.click(screen.getByRole('button', { name: 'Partite' }))
    fireEvent.click(await screen.findByRole('button', { name: /Turno 1 · Conclusa/ }))

    expect(await screen.findByText('Risultato: 5 – 3, giocata al tavolo'))
      .toBeInTheDocument()
    expect(await screen.findByText('Giocata presso Bar Belvedere · Tavolo 1')).toBeInTheDocument()
    expect(tournaments.getMatch)
      .toHaveBeenCalledWith('tournament-1', 'bracket-match-1')
  })

  it('registers exactly the required members for a squad tournament', async () => {
    const tournament = {
      id: 'squad-cup',
      organizationId: 'organization-1',
      venueIds: ['venue-1'],
      gameTypeId: 'game-type-1',
      name: 'Coppa Squadre',
      status: 'REGISTRATION_OPEN' as const,
      format: {
        type: 'SINGLE_ELIMINATION' as const,
        seeding: 'RANDOM' as const,
        thirdPlaceMatch: false,
      },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'SQUAD' as const,
      squadSize: 2,
      minParticipants: 2,
      registeredCount: 0,
      createdAt: '2026-12-01T10:00:00.000Z',
    }
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      registerParticipant: vi.fn().mockResolvedValue({}),
    })

    renderView(tournaments)
    await screen.findByRole('heading', { name: 'Coppa Squadre' })
    fireEvent.click(screen.getByRole('button', { name: 'Iscrizioni' }))

    fireEvent.change(await screen.findByLabelText('Nome squadra'), {
      target: { value: 'Le Tigri' },
    })
    fireEvent.change(screen.getByLabelText('ID giocatore 1'), {
      target: { value: 'player-1' },
    })
    fireEvent.change(screen.getByLabelText('Nome giocatore 1'), {
      target: { value: 'Giocatore Uno' },
    })
    fireEvent.change(screen.getByLabelText('ID giocatore 2'), {
      target: { value: 'player-2' },
    })
    fireEvent.change(screen.getByLabelText('Nome giocatore 2'), {
      target: { value: 'Giocatore Due' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Iscrivi partecipante' }))

    await waitFor(() => expect(tournaments.registerParticipant).toHaveBeenCalledWith(
      'squad-cup',
      {
        displayName: 'Le Tigri',
        members: [
          { playerId: 'player-1', displayName: 'Giocatore Uno' },
          { playerId: 'player-2', displayName: 'Giocatore Due' },
        ],
      },
    ))
  })

  it('creates a Round Robin tournament with the selected number of legs', async () => {
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([]),
      createTournament: vi.fn().mockResolvedValue({ id: 'round-robin-cup' }),
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: 'Crea torneo' }))

    fireEvent.change(await screen.findByLabelText('ID organizzazione'), {
      target: { value: 'organization-1' },
    })
    fireEvent.change(screen.getByLabelText('Tipologia di gioco'), {
      target: { value: 'game-type-1' },
    })
    fireEvent.change(screen.getByLabelText('Nome torneo'), {
      target: { value: 'Campionato' },
    })
    fireEvent.change(screen.getByLabelText('Formato'), {
      target: { value: 'ROUND_ROBIN' },
    })
    fireEvent.change(screen.getByLabelText('Incontri per coppia'), {
      target: { value: '2' },
    })
    fireEvent.click(await screen.findByLabelText('Bar Belvedere · Milano'))
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(tournaments.createTournament).toHaveBeenCalledWith(
      expect.objectContaining({
        organizationId: 'organization-1',
        venueIds: ['venue-1'],
        gameTypeId: 'game-type-1',
        name: 'Campionato',
        format: { type: 'ROUND_ROBIN', legs: 2 },
      }),
      expect.stringMatching(
        /^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
      ),
    ))
  })

  it('reuses the tournament idempotency key when retrying after an error', async () => {
    const createTournament = vi.fn()
      .mockRejectedValueOnce(new Error('Request timed out'))
      .mockResolvedValueOnce({ id: 'retried-cup' })
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([]),
      createTournament,
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: 'Crea torneo' }))
    fireEvent.change(await screen.findByLabelText('ID organizzazione'), {
      target: { value: 'organization-1' },
    })
    fireEvent.change(screen.getByLabelText('Tipologia di gioco'), {
      target: { value: 'game-type-1' },
    })
    fireEvent.change(screen.getByLabelText('Nome torneo'), {
      target: { value: 'Coppa' },
    })
    fireEvent.click(await screen.findByLabelText('Bar Centrale · Roma'))
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    expect(await screen.findByText('Request timed out')).toBeInTheDocument()
    const firstIdempotencyKey = createTournament.mock.calls[0][1]

    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(createTournament).toHaveBeenCalledTimes(2))
    expect(createTournament.mock.calls[1][1]).toBe(firstIdempotencyKey)
  })

  it('allows a draw result for a Round Robin match', async () => {
    const tournament = {
      id: 'round-robin-cup',
      organizationId: 'organization-1',
      venueIds: ['venue-1'],
      gameTypeId: 'game-type-1',
      name: 'Campionato',
      status: 'IN_PROGRESS' as const,
      format: { type: 'ROUND_ROBIN' as const, legs: 1 },
      scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
      participantKind: 'PLAYER' as const,
      squadSize: 1,
      minParticipants: 2,
      registeredCount: 2,
      createdAt: '2026-12-01T10:00:00.000Z',
    }
    const match = {
      id: 'round-robin-match',
      tournamentId: 'round-robin-cup',
      round: 1,
      slot: 0,
      status: 'READY' as const,
      sides: [
        { side: 'RED' as const, participantId: 'player-1', displayName: 'Rosso' },
        { side: 'BLUE' as const, participantId: 'player-2', displayName: 'Blu' },
      ],
    }
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
      setMatchResult: vi.fn().mockResolvedValue(match),
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: /Turno 1 · Da giocare/ }))
    fireEvent.change(await screen.findByLabelText('Punteggio di Rosso'), {
      target: { value: '2' },
    })
    fireEvent.change(screen.getByLabelText('Punteggio di Blu'), {
      target: { value: '2' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Registra risultato' }))

    await waitFor(() => expect(tournaments.setMatchResult).toHaveBeenCalledWith(
      'round-robin-cup',
      'round-robin-match',
      { redScore: 2, blueScore: 2 },
    ))
  })

  it('creates a single elimination tournament over two venues with every optional field', async () => {
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([]),
      createTournament: vi.fn().mockResolvedValue({ id: 'cup' }),
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: 'Crea torneo' }))
    fireEvent.change(await screen.findByLabelText('ID organizzazione'), {
      target: { value: 'organization-1' },
    })
    fireEvent.change(screen.getByLabelText('Tipologia di gioco'), { target: { value: 'game-type-1' } })
    fireEvent.change(screen.getByLabelText('Nome torneo'), { target: { value: 'Coppa' } })
    fireEvent.change(screen.getByLabelText('Descrizione (opzionale)'), { target: { value: 'Serata' } })
    fireEvent.change(screen.getByLabelText('Tabellone'), { target: { value: 'MANUAL' } })
    fireEvent.click(screen.getByLabelText('Finale per il terzo posto'))
    fireEvent.change(screen.getByLabelText('Partecipanti minimi'), { target: { value: '4' } })
    fireEvent.change(screen.getByLabelText('Partecipanti massimi (opzionale)'), { target: { value: '16' } })
    fireEvent.change(screen.getByLabelText('Inizio previsto (opzionale)'), {
      target: { value: '2027-01-10T20:00' },
    })
    fireEvent.change(screen.getByLabelText('Chiusura iscrizioni (opzionale)'), {
      target: { value: '2027-01-10T19:00' },
    })
    fireEvent.click(await screen.findByLabelText('Bar Belvedere · Milano'))
    fireEvent.click(screen.getByLabelText('Bar Centrale · Roma'))
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(tournaments.createTournament).toHaveBeenCalledWith(
      {
        organizationId: 'organization-1',
        venueIds: ['venue-1', 'venue-2'],
        gameTypeId: 'game-type-1',
        name: 'Coppa',
        description: 'Serata',
        minParticipants: 4,
        maxParticipants: 16,
        startsAt: new Date('2027-01-10T20:00').toISOString(),
        registrationClosesAt: new Date('2027-01-10T19:00').toISOString(),
        format: { type: 'SINGLE_ELIMINATION', seeding: 'MANUAL', thirdPlaceMatch: true },
      },
      expect.any(String),
    ))
  })

  it('does not create a tournament with fewer maximum than minimum participants', async () => {
    const tournaments = repository({ listTournaments: vi.fn().mockResolvedValue([]) })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: 'Crea torneo' }))
    fireEvent.change(await screen.findByLabelText('ID organizzazione'), {
      target: { value: 'organization-1' },
    })
    fireEvent.change(screen.getByLabelText('Tipologia di gioco'), { target: { value: 'game-type-1' } })
    fireEvent.change(screen.getByLabelText('Nome torneo'), { target: { value: 'Coppa' } })
    fireEvent.change(screen.getByLabelText('Partecipanti minimi'), { target: { value: '8' } })
    fireEvent.change(screen.getByLabelText('Partecipanti massimi (opzionale)'), { target: { value: '4' } })
    fireEvent.click(await screen.findByLabelText('Bar Belvedere · Milano'))
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    expect(await screen.findByText('I partecipanti massimi non possono essere meno dei minimi.'))
      .toBeInTheDocument()
    expect(tournaments.createTournament).not.toHaveBeenCalled()
  })

  it('changes limits and dates of a tournament with open registrations', async () => {
    const tournament = openTournament()
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      updateTournament: vi.fn().mockResolvedValue(tournament),
    })

    renderView(tournaments)
    const form = await screen.findByRole('form', { name: 'Modifica torneo' })
    fireEvent.change(within(form).getByLabelText('Partecipanti massimi'), { target: { value: '' } })
    fireEvent.change(within(form).getByLabelText('Inizio previsto'), {
      target: { value: '2027-02-01T21:00' },
    })
    fireEvent.click(within(form).getByRole('button', { name: 'Salva modifiche' }))

    await waitFor(() => expect(tournaments.updateTournament).toHaveBeenCalledWith('open-cup', {
      name: 'Coppa aperta',
      description: null,
      minParticipants: 2,
      maxParticipants: null,
      startsAt: new Date('2027-02-01T21:00').toISOString(),
      registrationClosesAt: null,
    }))
  })

  it('changes the venues of a tournament with open registrations', async () => {
    const tournament = openTournament()
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      updateTournament: vi.fn().mockResolvedValue(tournament),
    })

    renderView(tournaments)
    const form = await screen.findByRole('form', { name: 'Modifica torneo' })
    fireEvent.click(await within(form).findByLabelText('Bar Belvedere · Milano'))
    fireEvent.click(within(form).getByRole('button', { name: 'Salva modifiche' }))

    expect(await within(form).findByText('Scegli almeno un locale in cui si gioca il torneo.'))
      .toBeInTheDocument()
    expect(tournaments.updateTournament).not.toHaveBeenCalled()

    fireEvent.click(within(form).getByLabelText('Bar Centrale · Roma'))
    fireEvent.click(within(form).getByRole('button', { name: 'Salva modifiche' }))

    await waitFor(() => expect(tournaments.updateTournament).toHaveBeenCalledWith(
      'open-cup',
      expect.objectContaining({ venueIds: ['venue-2'] }),
    ))
  })

  it('shows a bye as a passed round, not as a 0–0 match', async () => {
    const tournament = { ...openTournament(), status: 'IN_PROGRESS' as const }
    const bye = {
      id: 'bye',
      tournamentId: 'open-cup',
      round: 1,
      slot: 0,
      status: 'COMPLETED' as const,
      sides: [{ side: 'RED' as const, participantId: 'player-1', displayName: 'Ada' }, { side: 'BLUE' as const }],
      result: { source: 'BYE' as const, winnerSide: 'RED' as const, redScore: 0, blueScore: 0, completedAt: '2026-12-01T10:00:00.000Z' },
    }
    renderView(repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([bye]),
      getMatch: vi.fn().mockResolvedValue(bye),
    }))

    fireEvent.click(await screen.findByRole('button', { name: /Ada.*Passa il turno/ }))

    expect(await screen.findByText('Risultato: Passa il turno')).toBeInTheDocument()
    expect(screen.queryByText(/0 – 0/)).not.toBeInTheDocument()
  })

  it('cancels a tournament only after the manager confirms', async () => {
    const tournament = openTournament()
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      cancelTournament: vi.fn().mockResolvedValue({ ...tournament, status: 'CANCELLED' }),
    })
    const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)

    renderView(tournaments)
    const cancel = await screen.findByRole('button', { name: 'Annulla torneo' })
    fireEvent.click(cancel)
    expect(tournaments.cancelTournament).not.toHaveBeenCalled()

    fireEvent.click(cancel)
    await waitFor(() => expect(tournaments.cancelTournament).toHaveBeenCalledWith('open-cup'))
    expect(confirm).toHaveBeenCalledTimes(2)
    confirm.mockRestore()
  })

  it('offers a venue manager only the venues it manages', async () => {
    const catalog = catalogMock()
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([]),
      createTournament: vi.fn().mockResolvedValue({ id: 'cup' }),
    })

    renderView(tournaments, { session: managerSession(['venue-2']), catalog })
    fireEvent.click(await screen.findByRole('button', { name: 'Crea torneo' }))

    expect(await screen.findByLabelText('Bar Centrale · Roma')).toBeChecked()
    expect(screen.queryByLabelText('Bar Belvedere · Milano')).not.toBeInTheDocument()
    expect(catalog.listVenues).toHaveBeenCalledWith('organization-1')
    fireEvent.change(screen.getByLabelText('Tipologia di gioco'), { target: { value: 'game-type-1' } })
    fireEvent.change(screen.getByLabelText('Nome torneo'), { target: { value: 'Coppa del bar' } })
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(tournaments.createTournament).toHaveBeenCalledWith(
      expect.objectContaining({ organizationId: 'organization-1', venueIds: ['venue-2'] }),
      expect.any(String),
    ))
  })

  it('shows the table of each ready match', async () => {
    const tournament = liveTournament()
    renderView(repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([
        readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' }),
        readyMatch('free', 'Carla', 'Dora'),
      ]),
    }))

    expect(await screen.findByRole('button', { name: /Ada – Bea.*Da giocare · Bar Belvedere · Tavolo 1/ }))
      .toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Carla – Dora.*Da giocare · Nessun tavolo/ }))
      .toBeInTheDocument()
  })

  it('puts a ready match on a table of the game of the tournament', async () => {
    const tournament = liveTournament()
    const match = readyMatch('free', 'Carla', 'Dora')
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
      putMatchOnTable: vi.fn().mockResolvedValue({ ...match, table: { venueId: 'venue-2', tableId: 'table-3' } }),
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: /Carla – Dora/ }))
    expect(await screen.findByText('Nessun tavolo')).toBeInTheDocument()
    const form = await screen.findByRole('form', { name: 'Tavolo della partita' })
    fireEvent.change(within(form).getByLabelText('Locale'), { target: { value: 'venue-1' } })
    expect(await within(form).findByRole('option', { name: 'Tavolo 1' })).toBeInTheDocument()
    expect(within(form).queryByRole('option', { name: 'Biliardo 1' })).not.toBeInTheDocument()
    fireEvent.change(within(form).getByLabelText('Locale'), { target: { value: 'venue-2' } })
    await within(form).findByRole('option', { name: 'Tavolo 3' })
    fireEvent.change(within(form).getByLabelText('Tavolo'), { target: { value: 'table-3' } })
    fireEvent.click(within(form).getByRole('button', { name: 'Metti sul tavolo' }))

    await waitFor(() => expect(tournaments.putMatchOnTable).toHaveBeenCalledWith(
      'live-cup',
      'free',
      { venueId: 'venue-2', tableId: 'table-3' },
    ))
    expect(await screen.findByText('Partita assegnata al tavolo.')).toBeInTheDocument()
    await waitFor(() => expect(tournaments.listMatches).toHaveBeenCalledTimes(2))
  })

  it('shows the message of the service when a table is refused', async () => {
    const tournament = liveTournament()
    const match = readyMatch('free', 'Carla', 'Dora')
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
      putMatchOnTable: vi.fn().mockRejectedValue(new Error(
        'Unable to put the tournament match on the table (HTTP 400): The table has another game type',
      )),
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: /Carla – Dora/ }))
    const form = await screen.findByRole('form', { name: 'Tavolo della partita' })
    fireEvent.change(within(form).getByLabelText('Locale'), { target: { value: 'venue-1' } })
    await within(form).findByRole('option', { name: 'Tavolo 1' })
    fireEvent.change(within(form).getByLabelText('Tavolo'), { target: { value: 'table-1' } })
    fireEvent.click(within(form).getByRole('button', { name: 'Metti sul tavolo' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('The table has another game type')
  })

  it('frees the table of a match without a result', async () => {
    const tournament = liveTournament()
    const match = readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' })
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
      freeMatchTable: vi.fn().mockResolvedValue(readyMatch('on-table', 'Ada', 'Bea')),
    })

    renderView(tournaments)
    fireEvent.click(await screen.findByRole('button', { name: /Ada – Bea/ }))
    expect(await screen.findByText('Tavolo: Bar Belvedere · Tavolo 1')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Sposta sul tavolo' })).toBeDisabled()
    fireEvent.click(screen.getByRole('button', { name: 'Libera tavolo' }))

    await waitFor(() => expect(tournaments.freeMatchTable).toHaveBeenCalledWith('live-cup', 'on-table'))
    expect(await screen.findByText('Tavolo liberato.')).toBeInTheDocument()
    await waitFor(() => expect(tournaments.listMatches).toHaveBeenCalledTimes(2))
  })

  it('lists the results that did not count with their reason and table', async () => {
    const tournament = liveTournament()
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([
        readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' }),
      ]),
      listRejectedResults: vi.fn().mockResolvedValue([{
        matchId: 'closed-match',
        tournamentMatchId: 'on-table',
        reason: 'OTHER_TABLE',
        venueId: 'venue-2',
        tableId: 'table-3',
        redScore: 10,
        blueScore: 7,
        endedAt: '2027-01-10T20:00:00.000Z',
        receivedAt: '2027-01-10T20:00:01.000Z',
      }]),
    })

    renderView(tournaments)
    const section = await screen.findByRole('region', { name: 'Risultati scartati' })

    expect(within(section).getByText('Giocata su un altro tavolo')).toBeInTheDocument()
    expect(within(section).getByText('10 – 7')).toBeInTheDocument()
    expect(await within(section).findByText('Ada – Bea')).toBeInTheDocument()
    expect(await within(section).findByText(/Bar Centrale · Tavolo 3/)).toBeInTheDocument()
    expect(tournaments.listRejectedResults).toHaveBeenCalledWith('live-cup', { limit: 100 })
  })

  it('hides the rejected results from who cannot read them', async () => {
    const tournament = liveTournament()
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([
        readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' }),
      ]),
      listRejectedResults: vi.fn().mockRejectedValue(
        new Error('Unable to load the rejected results (HTTP 403): Forbidden'),
      ),
    })

    const queryClient = testQueryClient()
    renderView(tournaments, { queryClient })
    await screen.findByRole('button', { name: /Ada – Bea.*Bar Belvedere · Tavolo 1/ })
    await waitFor(() => expect(
      queryClient.getQueryState(['tournament', 'live-cup', 'rejected-results'])?.status,
    ).toBe('error'))

    expect(tournaments.listRejectedResults).toHaveBeenCalledOnce()
    expect(screen.queryByRole('region', { name: 'Risultati scartati' })).not.toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('hides the organizer actions from a manager of only some venues of the tournament', async () => {
    const tournament = { ...openTournament(), venueIds: ['venue-1', 'venue-2'] }
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listRegistrations: vi.fn().mockResolvedValue([registration('Ada')]),
    })

    renderView(tournaments, { session: managerSession(['venue-2']) })
    expect(await screen.findByText('Locali: Bar Belvedere, Bar Centrale')).toBeInTheDocument()

    expect(screen.queryByRole('form', { name: 'Modifica torneo' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Avvia torneo' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Annulla torneo' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Iscrizioni' }))
    expect(await screen.findByText('Ada')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Iscrivi partecipante' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Testa di serie per Ada')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Ritira' })).not.toBeInTheDocument()
  })

  it('shows the organizer actions to a manager of every venue of the tournament', async () => {
    const tournament = { ...openTournament(), venueIds: ['venue-1', 'venue-2'] }
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listRegistrations: vi.fn().mockResolvedValue([registration('Ada')]),
    })

    renderView(tournaments, { session: managerSession(['venue-1', 'venue-2']) })

    expect(await screen.findByRole('button', { name: 'Avvia torneo' })).toBeInTheDocument()
    expect(screen.getByRole('form', { name: 'Modifica torneo' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Iscrizioni' }))
    expect(await screen.findByRole('button', { name: 'Iscrivi partecipante' })).toBeInTheDocument()
    expect(screen.getByLabelText('Testa di serie per Ada')).toBeInTheDocument()
  })

  it('leaves a tournament without venues to the platform administrator', async () => {
    const tournament = { ...openTournament(), venueIds: [] }
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
    })

    const manager = renderView(tournaments, { session: managerSession(['venue-1', 'venue-2']) })
    expect(await screen.findByText('Tutti i locali dell’organizzazione')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Avvia torneo' })).not.toBeInTheDocument()
    manager.unmount()

    renderView(tournaments, { session: adminSession() })
    expect(await screen.findByRole('button', { name: 'Avvia torneo' })).toBeInTheDocument()
  })

  it('reads a tournament without the venue set as a tournament of every venue', async () => {
    const tournament = { ...openTournament(), venueIds: undefined as unknown as string[] }
    renderView(repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
    }))

    expect(await screen.findByText('Tutti i locali dell’organizzazione')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Avvia torneo' })).toBeInTheDocument()
  })

  it('offers a manager of one venue only its venue and only its tables', async () => {
    const tournament = liveTournament()
    const free = readyMatch('free', 'Carla', 'Dora')
    const elsewhere = readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' })
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([free, elsewhere]),
      getMatch: vi.fn().mockImplementation(async (_id: string, matchId: string) =>
        [free, elsewhere].find((match) => match.id === matchId)),
    })

    renderView(tournaments, { session: managerSession(['venue-2']) })
    fireEvent.click(await screen.findByRole('button', { name: /Carla – Dora/ }))
    const form = await screen.findByRole('form', { name: 'Tavolo della partita' })

    expect(within(form).getAllByRole('option', { name: /Bar/ }).map((option) => option.textContent))
      .toEqual(['Bar Centrale'])
    expect(await within(form).findByRole('option', { name: 'Tavolo 3' })).toBeInTheDocument()
    expect(screen.queryByLabelText('Punteggio di Carla')).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: /Ada – Bea/ }))
    expect(await screen.findByText('Tavolo: Bar Belvedere · Tavolo 1')).toBeInTheDocument()
    expect(screen.getByText('Il tavolo è in un locale che non gestisci.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Libera tavolo' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Sposta sul tavolo' })).toBeDisabled()
    expect(screen.queryByLabelText('Locale')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Punteggio di Ada')).not.toBeInTheDocument()
    expect(tournaments.freeMatchTable).not.toHaveBeenCalled()
  })

  it('lets the manager of the venue of the table free it and enter the result', async () => {
    const tournament = liveTournament()
    const match = readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' })
    const tournaments = repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
    })

    renderView(tournaments, { session: managerSession(['venue-1']) })
    fireEvent.click(await screen.findByRole('button', { name: /Ada – Bea/ }))

    expect(await screen.findByRole('button', { name: 'Libera tavolo' })).toBeEnabled()
    expect(screen.getByLabelText('Punteggio di Ada')).toBeInTheDocument()
    expect(screen.queryByText('Il tavolo è in un locale che non gestisci.')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Annulla torneo' })).not.toBeInTheDocument()
  })

  it('shows no table form once the tournament is cancelled', async () => {
    const tournament = { ...liveTournament(), status: 'CANCELLED' as const }
    const match = readyMatch('on-table', 'Ada', 'Bea', { venueId: 'venue-1', tableId: 'table-1' })
    renderView(repository({
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
    }))

    fireEvent.click(await screen.findByRole('button', { name: /Ada – Bea/ }))

    expect(await screen.findByText('Tavolo: Bar Belvedere · Tavolo 1')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: 'Tavolo della partita' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Libera tavolo' })).not.toBeInTheDocument()
  })
})

function adminSession(): UserSession {
  return {
    user: { id: 'admin-1', name: 'Amministratore', email: 'admin@example.com' },
    role: 'platform_admin',
    permissions: ['tournaments:write'],
    token: { accessToken: 'token' },
    expiresAt: '2027-01-02T00:00:00.000Z',
  }
}

function registration(displayName: string) {
  return {
    id: `registration-${displayName}`,
    tournamentId: 'open-cup',
    participantId: `player-${displayName}`,
    displayName,
    members: [{ playerId: `player-${displayName}`, displayName }],
    registeredAt: '2026-12-01T10:00:00.000Z',
  }
}

function managerSession(venueIds: string[]): UserSession {
  return {
    user: {
      id: 'manager-1',
      name: 'Gestore',
      email: 'gestore@example.com',
      organizationId: 'organization-1',
      venueIds,
    },
    role: 'venue_manager',
    permissions: ['tournaments:write'],
    token: { accessToken: 'token' },
    expiresAt: '2027-01-02T00:00:00.000Z',
  }
}

function liveTournament() {
  return {
    ...openTournament(),
    id: 'live-cup',
    name: 'Coppa in corso',
    venueIds: ['venue-1', 'venue-2'],
    status: 'IN_PROGRESS' as const,
    registeredCount: 4,
  }
}

function readyMatch(id: string, red: string, blue: string, table?: { venueId: string; tableId: string }) {
  return {
    id,
    tournamentId: 'live-cup',
    round: 1,
    slot: 0,
    status: 'READY' as const,
    sides: [
      { side: 'RED' as const, participantId: `${id}-red`, displayName: red },
      { side: 'BLUE' as const, participantId: `${id}-blue`, displayName: blue },
    ],
    ...(table ? { table } : {}),
  }
}

function openTournament() {
  return {
    id: 'open-cup',
    organizationId: 'organization-1',
    venueIds: ['venue-1'],
    gameTypeId: 'game-type-1',
    name: 'Coppa aperta',
    status: 'REGISTRATION_OPEN' as const,
    format: { type: 'SINGLE_ELIMINATION' as const, seeding: 'RANDOM' as const, thirdPlaceMatch: false },
    scoring: { win: 3, draw: 1, loss: 0, tiebreakers: [] },
    participantKind: 'PLAYER' as const,
    squadSize: 1,
    minParticipants: 2,
    maxParticipants: 8,
    registeredCount: 0,
    createdAt: '2026-12-01T10:00:00.000Z',
  }
}

function repository(overrides: Partial<TournamentRepository>): TournamentRepository {
  return {
    listTournaments: vi.fn(),
    getTournament: vi.fn(),
    listRegistrations: vi.fn().mockResolvedValue([]),
    listMatches: vi.fn().mockResolvedValue([]),
    getMatch: vi.fn(),
    getStandings: vi.fn().mockResolvedValue([]),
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
    listRejectedResults: vi.fn().mockResolvedValue([]),
    ...overrides,
  }
}
