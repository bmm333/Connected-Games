import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import type { Tournament, TournamentRepository } from '@domain/tournament/TournamentRepository'
import type { ConsoleDependencies } from '../composition-root'
import { ConsoleDependenciesContext } from '../dependencies'
import { TournamentManagerView } from './TournamentManagerView'

function renderView(
  tournaments: TournamentRepository,
  game = { id: 'game-type-1', name: 'Calcio balilla', pointsToWin: 10 },
) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  const dependencies = {
    tournaments,
    catalog: {
      listGameTypes: vi.fn().mockResolvedValue([game]),
      listVenues: vi.fn().mockResolvedValue([]),
    },
    consoleAuth: { getCurrentSession: vi.fn().mockResolvedValue(undefined) },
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
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([]),
      getTournament: vi.fn(),
      listRegistrations: vi.fn(),
      listMatches: vi.fn(),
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
    }

    renderView(tournaments)

    expect(await screen.findByText('Nessun torneo visibile per questa sessione.'))
      .toBeInTheDocument()
    expect(tournaments.listTournaments).toHaveBeenCalledOnce()
  })

  it('loads tournament details and standings through the repository', async () => {
    const tournament = {
      id: 'tournament-1',
      organizationId: 'organization-1',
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
        completedAt: '2026-12-01T10:00:00.000Z',
      },
    }
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listRegistrations: vi.fn().mockResolvedValue([]),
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
    }

    renderView(tournaments)

    expect(await screen.findByRole('heading', { name: 'Coppa Demo' }))
      .toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Classifica' }))

    expect(await screen.findByText('Giocatore Uno')).toBeInTheDocument()
    expect(tournaments.getTournament).toHaveBeenCalledWith('tournament-1')
    expect(tournaments.getStandings).toHaveBeenCalledWith('tournament-1')

    fireEvent.click(screen.getByRole('button', { name: 'Partite' }))
    fireEvent.click(await screen.findByRole('button', { name: /Turno 1 · Conclusa/ }))

    expect(await screen.findByText('Risultato: 5 – 3, giocata al tavolo'))
      .toBeInTheDocument()
    expect(tournaments.getMatch)
      .toHaveBeenCalledWith('tournament-1', 'bracket-match-1')
  })

  it('registers exactly the required members for a squad tournament', async () => {
    const tournament = {
      id: 'squad-cup',
      organizationId: 'organization-1',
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
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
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
      registerParticipant: vi.fn().mockResolvedValue({}),
      updateRegistrationSeed: vi.fn(),
      withdrawRegistration: vi.fn(),
      setMatchResult: vi.fn(),
    }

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
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([]),
      getTournament: vi.fn(),
      listRegistrations: vi.fn(),
      listMatches: vi.fn(),
      getMatch: vi.fn(),
      getStandings: vi.fn(),
      createTournament: vi.fn().mockResolvedValue({ id: 'round-robin-cup' }),
      updateTournament: vi.fn(),
      deleteTournament: vi.fn(),
      publishTournament: vi.fn(),
      startTournament: vi.fn(),
      cancelTournament: vi.fn(),
      registerParticipant: vi.fn(),
      updateRegistrationSeed: vi.fn(),
      withdrawRegistration: vi.fn(),
      setMatchResult: vi.fn(),
    }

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
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(tournaments.createTournament).toHaveBeenCalledWith(
      expect.objectContaining({
        organizationId: 'organization-1',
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
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([]),
      getTournament: vi.fn(),
      listRegistrations: vi.fn(),
      listMatches: vi.fn(),
      getMatch: vi.fn(),
      getStandings: vi.fn(),
      createTournament,
      updateTournament: vi.fn(),
      deleteTournament: vi.fn(),
      publishTournament: vi.fn(),
      startTournament: vi.fn(),
      cancelTournament: vi.fn(),
      registerParticipant: vi.fn(),
      updateRegistrationSeed: vi.fn(),
      withdrawRegistration: vi.fn(),
      setMatchResult: vi.fn(),
    }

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
    const tournaments: TournamentRepository = {
      listTournaments: vi.fn().mockResolvedValue([tournament]),
      getTournament: vi.fn().mockResolvedValue(tournament),
      listRegistrations: vi.fn().mockResolvedValue([]),
      listMatches: vi.fn().mockResolvedValue([match]),
      getMatch: vi.fn().mockResolvedValue(match),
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
      setMatchResult: vi.fn().mockResolvedValue(match),
    }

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

  it('creates a single elimination tournament with every optional field', async () => {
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
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(tournaments.createTournament).toHaveBeenCalledWith(
      {
        organizationId: 'organization-1',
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

  describe('result of a chess match', () => {
    const chess = { id: 'game-type-1', name: 'Scacchi', pointsToWin: 1 }
    const match = {
      id: 'chess-match',
      tournamentId: 'open-cup',
      round: 1,
      slot: 0,
      status: 'READY' as const,
      sides: [
        { side: 'RED' as const, participantId: 'player-1', displayName: 'Anna' },
        { side: 'BLUE' as const, participantId: 'player-2', displayName: 'Bruno' },
      ],
    }

    async function openMatch(format: Tournament['format']) {
      const tournament: Tournament = { ...openTournament(), status: 'IN_PROGRESS', format }
      const tournaments = repository({
        listTournaments: vi.fn().mockResolvedValue([tournament]),
        getTournament: vi.fn().mockResolvedValue(tournament),
        listMatches: vi.fn().mockResolvedValue([match]),
        getMatch: vi.fn().mockResolvedValue(match),
        setMatchResult: vi.fn().mockResolvedValue(match),
      })
      renderView(tournaments, chess)
      fireEvent.click(await screen.findByRole('button', { name: /Turno 1 · Da giocare/ }))
      await screen.findByRole('group', { name: 'Chi ha vinto?' })
      return tournaments
    }

    it.each([
      ['Anna', { redScore: 1, blueScore: 0, winnerSide: 'RED' }],
      ['Bruno', { redScore: 0, blueScore: 1, winnerSide: 'BLUE' }],
      ['Patta', { redScore: 0, blueScore: 0 }],
    ])('records %s in a round robin', async (choice, result) => {
      const tournaments = await openMatch({ type: 'ROUND_ROBIN', legs: 1 })

      expect(screen.queryByLabelText(/Punteggio/)).not.toBeInTheDocument()
      fireEvent.click(screen.getByRole('button', { name: choice }))

      await waitFor(() => expect(tournaments.setMatchResult)
        .toHaveBeenCalledWith('open-cup', 'chess-match', result))
    })

    it('has no draw in a single elimination', async () => {
      await openMatch({ type: 'SINGLE_ELIMINATION', seeding: 'RANDOM', thirdPlaceMatch: false })

      expect(screen.getByRole('button', { name: 'Anna' })).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: 'Patta' })).not.toBeInTheDocument()
    })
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
})

function openTournament() {
  return {
    id: 'open-cup',
    organizationId: 'organization-1',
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
    ...overrides,
  }
}
