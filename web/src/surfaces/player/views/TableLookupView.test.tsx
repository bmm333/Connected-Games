import { MemoryRouter, Route, Routes } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SeatHttpError } from '@domain/simulator'
import { createTestQueryClient, renderWithProviders, screen, waitFor } from '../../../test/test-utils'
import { TableLookupView } from './TableLookupView'

const mocks = vi.hoisted(() => ({
  getStoredSession: vi.fn(),
  createGuestSession: vi.fn(),
  getCurrentMatch: vi.fn(),
  takeSeat: vi.fn(),
  leaveSeat: vi.fn(),
  getSeatRequest: vi.fn(),
}))

vi.mock('../composition-root', () => ({
  getPlayerDependencies: () => ({
    auth: { getStoredSession: mocks.getStoredSession, createGuestSession: mocks.createGuestSession },
    catalog: {
      resolveTableByCode: async () => ({
        table: { id: 'table-id', venueId: 'venue-id', name: 'Tavolo 1' },
        venue: { name: 'Belvedere' },
        gameType: { name: 'Calciobalilla' },
      }),
    },
    matches: { getCurrentMatch: mocks.getCurrentMatch },
    seats: { takeSeat: mocks.takeSeat, leaveSeat: mocks.leaveSeat, getSeatRequest: mocks.getSeatRequest },
  }),
}))

const guest = { id: 'session-id', kind: 'guest', playerId: 'player-id', displayName: 'Ada' }
const SLOW = { timeout: 4_000 }

function openTable(path = '/table/t1?join=abc', queryClient = createTestQueryClient()) {
  return renderWithProviders(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/table/:code" element={<TableLookupView />} />
        <Route path="/match/:id" element={<p>Pagina della partita</p>} />
      </Routes>
    </MemoryRouter>,
    { queryClient },
  )
}

const takeRed = async (user: ReturnType<typeof openTable>['user']) =>
  user.click(await screen.findByRole('button', { name: 'Lato rosso' }))

describe('seat at a table', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    mocks.getStoredSession.mockResolvedValue(guest)
    mocks.getCurrentMatch.mockResolvedValue(undefined)
    mocks.takeSeat.mockResolvedValue({ id: 'join-1', status: 'PENDING' })
    mocks.getSeatRequest.mockResolvedValue({ id: 'join-1', status: 'ACCEPTED' })
  })

  it('takes a seat with the code of the QR and follows the request', async () => {
    mocks.getSeatRequest.mockResolvedValueOnce({ id: 'join-1', status: 'PENDING' })
    const { user } = openTable()

    expect(await screen.findByLabelText('Nome in partita')).toHaveValue('Ada')
    await takeRed(user)

    expect(await screen.findByRole('heading', { name: 'Il tuo posto: lato rosso' }, SLOW)).toBeInTheDocument()
    expect(mocks.takeSeat).toHaveBeenCalledExactlyOnceWith({
      tableId: 'table-id', venueId: 'venue-id', side: 'RED', joinCode: 'abc', displayName: 'Ada',
    })
    expect(mocks.createGuestSession).not.toHaveBeenCalled()
  })

  it('gives a visitor a guest session first', async () => {
    mocks.getStoredSession.mockResolvedValue(undefined)
    mocks.createGuestSession.mockResolvedValue({ ...guest, displayName: 'Bo' })
    const { user } = openTable()

    await user.type(await screen.findByLabelText('Nome in partita'), 'B')
    expect(screen.getByRole('button', { name: 'Lato rosso' })).toBeDisabled()
    await user.type(screen.getByLabelText('Nome in partita'), 'o')
    await takeRed(user)

    await waitFor(() => expect(mocks.takeSeat).toHaveBeenCalledOnce())
    expect(mocks.createGuestSession).toHaveBeenCalledExactlyOnceWith('Bo')
    expect(mocks.createGuestSession.mock.invocationCallOrder[0])
      .toBeLessThan(mocks.takeSeat.mock.invocationCallOrder[0]!)
  })

  it('asks for a scan when the link has no join code', async () => {
    openTable('/table/t1')

    expect(await screen.findByRole('link', { name: 'Inquadra il QR' })).toHaveAttribute('href', '/scan-table')
    expect(screen.queryByRole('button', { name: 'Lato rosso' })).not.toBeInTheDocument()
  })

  it('asks to scan again when the code is old', async () => {
    mocks.getSeatRequest.mockResolvedValue({ id: 'join-1', status: 'REFUSED', reason: 'BAD_CODE' })
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('alert')).toHaveTextContent('Inquadra di nuovo il QR')
    expect(screen.queryByRole('button', { name: 'Lato rosso' })).not.toBeInTheDocument()
  })

  it.each([
    ['SIDE_TAKEN', 'già occupato'],
    ['UNKNOWN_TABLE', 'non riconosce'],
  ])('lets the player try again after %s', async (reason, text) => {
    mocks.getSeatRequest.mockResolvedValue({ id: 'join-1', status: 'REFUSED', reason })
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('alert')).toHaveTextContent(text)
    expect(screen.getByRole('button', { name: 'Lato blu' })).toBeEnabled()
  })

  it('shows the seat that the player already has', async () => {
    mocks.getSeatRequest.mockResolvedValue({ id: 'join-1', status: 'REFUSED', reason: 'ALREADY_SEATED' })
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('heading', { name: 'Hai già un posto a questo tavolo' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Lascia il posto' })).toBeEnabled()
  })

  it('keeps asking after NO_ANSWER, because the hub can still accept', async () => {
    mocks.getSeatRequest.mockResolvedValueOnce({ id: 'join-1', status: 'REFUSED', reason: 'NO_ANSWER' })
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('alert')).toHaveTextContent('non ha ancora risposto')
    expect(await screen.findByRole('heading', { name: 'Il tuo posto: lato rosso' }, { timeout: 7_000 }))
      .toBeInTheDocument()
  }, 10_000)

  it('does not wait for ever when the request cannot be followed', async () => {
    mocks.getSeatRequest.mockRejectedValue(new SeatHttpError(404))
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('alert')).toHaveTextContent('non ha ancora risposto')
    expect(screen.getByRole('button', { name: 'Lato rosso' })).toBeEnabled()
  })

  it.each([
    [503, 'non è collegato'],
    [429, 'Troppe richieste'],
    [403, 'non è di un giocatore'],
  ])('explains HTTP %i and does not send the request again', async (status, text) => {
    mocks.takeSeat.mockRejectedValue(new SeatHttpError(status))
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('alert')).toHaveTextContent(text)
    expect(mocks.takeSeat).toHaveBeenCalledOnce()
  })

  it('asks for a name again when the session is over', async () => {
    mocks.takeSeat.mockRejectedValue(new SeatHttpError(401))
    const { user } = openTable()
    await takeRed(user)

    expect(await screen.findByRole('alert')).toHaveTextContent('La sessione è scaduta')
    expect(screen.getByLabelText('Nome in partita')).toHaveValue('')
  })

  it('remembers the seat when the player comes back, and frees it', async () => {
    const queryClient = createTestQueryClient()
    const first = openTable(undefined, queryClient)
    await takeRed(first.user)
    await screen.findByRole('heading', { name: 'Il tuo posto: lato rosso' }, SLOW)
    first.unmount()

    const { user } = openTable('/table/t1', queryClient)
    mocks.leaveSeat.mockResolvedValue({ id: 'leave-1', status: 'PENDING' })
    await user.click(await screen.findByRole('button', { name: 'Lascia il posto' }))

    expect(await screen.findByRole('link', { name: 'Inquadra il QR' }, SLOW)).toBeInTheDocument()
    expect(mocks.leaveSeat).toHaveBeenCalledExactlyOnceWith('table-id', 'venue-id')
    expect(mocks.getSeatRequest).toHaveBeenLastCalledWith('leave-1')
  })

  it('opens the match of the player when it starts, not the one played before', async () => {
    const match = (id: string) => ({
      id, status: 'IN_PROGRESS', sides: [{ side: 'RED', participantId: 'player-id' }, { side: 'BLUE' }],
    })
    mocks.getCurrentMatch.mockResolvedValue(match('before'))
    const { user } = openTable()
    await takeRed(user)
    await screen.findByRole('heading', { name: 'Il tuo posto: lato rosso' }, SLOW)
    await waitFor(() => expect(mocks.getCurrentMatch).toHaveBeenCalledTimes(2))
    expect(screen.queryByText('Pagina della partita')).not.toBeInTheDocument()

    mocks.getCurrentMatch.mockResolvedValue(match('next'))
    expect(await screen.findByText('Pagina della partita', undefined, SLOW)).toBeInTheDocument()
  }, 10_000)
})
