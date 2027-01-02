import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { UserSession } from '@domain/console/auth/UserSession'
import type { PairedDevice } from '@domain/monitoring/DeviceRepository'
import type { HubState } from '@domain/monitoring/MonitoringRepository'
import { ThemeProvider } from '@ui'
import { DeviceMonitorView } from './DeviceMonitorView'

const mocks = vi.hoisted(() => ({
  getCurrentSession: vi.fn(),
  getVenue: vi.fn(),
  listVenues: vi.fn(),
  listTables: vi.fn(),
  getVenueHub: vi.fn(),
  listTablesActivity: vi.fn(),
  listHubs: vi.fn(),
  listVenueDevices: vi.fn(),
  unpairDevice: vi.fn(),
}))

vi.mock('../dependencies', () => ({
  useConsoleDependencies: () => ({
    consoleAuth: { getCurrentSession: mocks.getCurrentSession },
    catalog: {
      getVenue: mocks.getVenue,
      listVenues: mocks.listVenues,
      listTables: mocks.listTables,
    },
    monitoring: {
      getVenueHub: mocks.getVenueHub,
      listTablesActivity: mocks.listTablesActivity,
      listHubs: mocks.listHubs,
    },
    devices: {
      listVenueDevices: mocks.listVenueDevices,
      unpairDevice: mocks.unpairDevice,
    },
  }),
}))

const NOW = '2027-01-02T15:00:00.000Z'

const VENUE_NAMES: Record<string, string> = {
  'venue-1': 'Locale Uno',
  'venue-2': 'Locale Due',
  'venue-3': 'Bar Tre',
}

function session(overrides: Partial<UserSession> & { venueIds?: string[] } = {}): UserSession {
  const { venueIds = ['venue-1'], ...rest } = overrides
  return {
    user: {
      id: 'user-1',
      name: 'Gestore',
      email: 'gestore@example.com',
      ...(venueIds.length > 0 ? { venueId: venueIds[0] } : {}),
      venueIds,
    },
    role: 'venue_manager',
    permissions: ['overview:view', 'tables:read', 'tournaments:write', 'devices:read', 'devices:write'],
    token: { accessToken: 'token' },
    expiresAt: '2027-01-03T00:00:00.000Z',
    ...rest,
  }
}

const onlineHub: HubState = {
  venueId: 'venue-1',
  online: true,
  since: '2027-01-02T12:00:00.000Z',
  lastStatusAt: '2027-01-02T14:59:00.000Z',
  version: '1.4.0',
  tables: ['table-1', 'table-2'],
  pendingEvents: 2,
  localBroker: false,
}

const screenOfTable1: PairedDevice = {
  id: 'device-1',
  venueId: 'venue-1',
  tableId: 'table-1',
  surface: 'KIOSK',
  pairedAt: '2026-12-20T12:00:00.000Z',
  lastSeenAt: '2027-01-02T14:45:00.000Z',
}

function renderView() {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ThemeProvider>
        <MemoryRouter>
          <DeviceMonitorView />
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  )
}

async function card(title: string): Promise<HTMLElement> {
  const heading = await screen.findByRole('heading', { name: title })
  const element = heading.closest<HTMLElement>('.cg-card')
  if (!element) throw new Error(`No card for ${title}`)
  return element
}

function metricValue(container: HTMLElement, label: string): string | null | undefined {
  return within(container).getByText(label).nextElementSibling?.textContent
}

describe('DeviceMonitorView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date(NOW))
    mocks.getCurrentSession.mockResolvedValue(session())
    mocks.getVenue.mockImplementation(async (venueId: string) => ({
      id: venueId,
      name: VENUE_NAMES[venueId],
      city: 'Milano',
      type: 'PUBLIC',
      address: 'Via Roma 1',
      organizationId: 'organization-1',
    }))
    mocks.listVenues.mockResolvedValue(Object.entries(VENUE_NAMES).map(([id, name]) => ({
      id,
      name,
      city: 'Milano',
      type: 'PUBLIC',
    })))
    mocks.listTables.mockImplementation(async (venueId: string) => [1, 2, 3].map((number) => ({
      id: venueId === 'venue-1' ? `table-${number}` : `${venueId}-table-${number}`,
      venueId,
      name: `Tavolo ${number}`,
      code: `T${number}`,
      gameTypeId: 'foosball',
      status: 'FREE',
    })))
    mocks.getVenueHub.mockImplementation(async (venueId: string) => ({ ...onlineHub, venueId }))
    mocks.listTablesActivity.mockImplementation(async (venueId: string) => venueId === 'venue-1'
      ? [
        { tableId: 'table-1', lastEventAt: '2027-01-02T14:58:00.000Z', currentMatchId: 'match-1' },
        { tableId: 'table-2', lastEventAt: '2027-01-02T13:30:00.000Z' },
      ]
      : [])
    mocks.listHubs.mockResolvedValue([])
    mocks.listVenueDevices.mockImplementation(async (venueId: string) =>
      venueId === 'venue-1' ? [screenOfTable1] : [])
    mocks.unpairDevice.mockResolvedValue(undefined)
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('shows the hub, the tables and the screens of the venue of the manager', async () => {
    renderView()

    expect(await screen.findByRole('heading', { name: 'Locale Uno' })).toBeInTheDocument()
    const hub = await card('Hub')
    expect(await within(hub).findByText('Online')).toBeInTheDocument()
    expect(within(hub).getByText('3 ore').parentElement).toHaveTextContent('da 3 ore')
    expect(metricValue(hub, 'Ultimo stato')).toBe('1 minuto fa')
    expect(metricValue(hub, 'Versione')).toBe('1.4.0')
    expect(metricValue(hub, 'Eventi da inviare')).toBe('2')
    expect(metricValue(hub, 'Broker del locale')).toBe('Non collegato')

    const tables = await card('Tavoli')
    const busy = (await within(tables).findByText('Tavolo 1')).closest('li')
    expect(busy).toHaveTextContent('Ultimo evento 2 minuti fa')
    expect(within(tables).getByRole('link', { name: 'Partita in corso su Tavolo 1' }))
      .toHaveAttribute('href', '/live')
    const played = within(tables).getByText('Tavolo 2').closest('li')
    expect(played).toHaveTextContent('Ultimo evento 1 ora fa')
    expect(played).toHaveTextContent('Libero')
    const unused = within(tables).getByText('Tavolo 3').closest('li')
    expect(unused).toHaveTextContent('Nessun evento ricevuto')
    expect(unused).toHaveTextContent('Libero')

    const screens = await card('Schermi associati')
    const paired = (await within(screens).findByText('Tavolo 1')).closest('li')
    expect(paired).toHaveTextContent(/Schermo del tavolo · associato il 20 dic 2026/)
    expect(paired).toHaveTextContent('Ultimo contatto 15 minuti fa')
    expect(within(screens).getByRole('button', { name: 'Scollega lo schermo di Tavolo 1' })).toBeEnabled()

    expect(screen.getByRole('link', { name: 'Genera codice di associazione' }))
      .toHaveAttribute('href', '/devices/add')
    expect(screen.queryByLabelText('Seleziona locale')).not.toBeInTheDocument()
    expect(mocks.getVenueHub).toHaveBeenCalledWith('venue-1')
    expect(mocks.listTablesActivity).toHaveBeenCalledWith('venue-1')
    expect(mocks.listVenueDevices).toHaveBeenCalledWith('venue-1')
    expect(mocks.listHubs).not.toHaveBeenCalled()
  })

  it('switches between the venues of a manager of several venues', async () => {
    mocks.getCurrentSession.mockResolvedValue(session({ venueIds: ['venue-1', 'venue-2'] }))

    renderView()

    const select = await screen.findByLabelText('Seleziona locale')
    await waitFor(() => expect(within(select).getByRole('option', { name: 'Locale Due' })).toBeInTheDocument())
    expect(await screen.findByRole('heading', { name: 'Locale Uno' })).toBeInTheDocument()

    fireEvent.change(select, { target: { value: 'venue-2' } })

    expect(await screen.findByRole('heading', { name: 'Locale Due' })).toBeInTheDocument()
    expect(await screen.findByText('Nessuno schermo associato ai tavoli di questo locale.')).toBeInTheDocument()
    const tables = await card('Tavoli')
    expect(await within(tables).findByText('Tavolo 3')).toBeInTheDocument()
    expect(within(tables).queryByRole('link', { name: /Partita in corso/ })).not.toBeInTheDocument()
    expect(mocks.getVenueHub).toHaveBeenCalledWith('venue-2')
    expect(mocks.listTablesActivity).toHaveBeenCalledWith('venue-2')
    expect(mocks.listTables).toHaveBeenCalledWith('venue-2')
    expect(mocks.listVenueDevices).toHaveBeenCalledWith('venue-2')
  })

  it('says the hub never connected when Match has no state for the venue', async () => {
    mocks.getVenueHub.mockResolvedValue(undefined)

    renderView()

    const hub = await card('Hub')
    expect(await within(hub).findByText(/Hub mai collegato/)).toBeInTheDocument()
    expect(within(hub).queryByText('Online')).not.toBeInTheDocument()
    expect(within(hub).queryByText('Offline')).not.toBeInTheDocument()
  })

  it('shows an offline hub and the time of its last status', async () => {
    mocks.getVenueHub.mockResolvedValue({
      ...onlineHub,
      online: false,
      since: '2027-01-02T14:50:00.000Z',
      localBroker: true,
      pendingEvents: 0,
    })

    renderView()

    const hub = await card('Hub')
    expect(await within(hub).findByText('Offline')).toBeInTheDocument()
    expect(within(hub).getByText('10 minuti').parentElement).toHaveTextContent('da 10 minuti')
    expect(metricValue(hub, 'Broker del locale')).toBe('Collegato')
    expect(metricValue(hub, 'Eventi da inviare')).toBe('0')
  })

  it('unpairs a screen only after the manager confirms, then reloads the screens', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
    mocks.listVenueDevices
      .mockResolvedValueOnce([screenOfTable1])
      .mockResolvedValueOnce([])

    renderView()

    const screens = await card('Schermi associati')
    const unpair = await within(screens).findByRole('button', { name: 'Scollega lo schermo di Tavolo 1' })
    fireEvent.click(unpair)
    expect(mocks.unpairDevice).not.toHaveBeenCalled()

    fireEvent.click(unpair)

    expect(await within(screens).findByText('Schermo scollegato.')).toBeInTheDocument()
    expect(mocks.unpairDevice).toHaveBeenCalledWith('device-1')
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(confirm.mock.calls[1][0]).toMatch(/Scollegare lo schermo di Tavolo 1\?/)
    expect(await within(screens).findByText('Nessuno schermo associato ai tavoli di questo locale.'))
      .toBeInTheDocument()
    expect(mocks.listVenueDevices).toHaveBeenCalledTimes(2)
    confirm.mockRestore()
  })

  it('keeps the screen and shows an error when unpairing fails', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    mocks.unpairDevice.mockRejectedValue(new Error('Unable to unpair the screen (HTTP 403)'))

    renderView()

    const screens = await card('Schermi associati')
    fireEvent.click(await within(screens).findByRole('button', { name: 'Scollega lo schermo di Tavolo 1' }))

    expect(await within(screens).findByRole('alert')).toHaveTextContent('Impossibile scollegare lo schermo. Riprova.')
    expect(within(screens).getByText('Tavolo 1')).toBeInTheDocument()
    expect(mocks.listVenueDevices).toHaveBeenCalledOnce()
    confirm.mockRestore()
  })

  it('lists every hub to the platform admin, offline first, and opens the venue of a hub', async () => {
    mocks.getCurrentSession.mockResolvedValue(session({
      role: 'platform_admin',
      venueIds: [],
      permissions: ['overview:view', 'tables:read', 'tables:write', 'devices:read', 'devices:write'],
    }))
    mocks.listHubs.mockResolvedValue([
      { venueId: 'venue-1', online: true, since: '2027-01-01T15:00:00.000Z', lastStatusAt: '2027-01-02T14:59:30.000Z', version: '1.4.0' },
      { venueId: 'venue-2', online: false, since: '2027-01-02T14:00:00.000Z', pendingEvents: 4 },
      { venueId: 'venue-3', online: false, since: '2027-01-02T14:30:00.000Z' },
    ])
    mocks.getVenueHub.mockImplementation(async (venueId: string) => ({
      ...onlineHub,
      venueId,
      online: venueId === 'venue-1',
    }))

    renderView()

    const list = await screen.findByRole('list', { name: 'Hub della piattaforma' })
    await waitFor(() => expect(within(list).getAllByRole('button')[0]).toHaveTextContent('Bar Tre'))
    const [first, second, third] = within(list).getAllByRole('button')
    expect(first).toHaveTextContent('Bar TreOfflineda 30 minutiNessuno stato ricevuto')
    expect(second).toHaveTextContent('Locale DueOfflineda 1 ora')
    expect(second).toHaveTextContent('4 eventi da inviare')
    expect(third).toHaveTextContent('Locale UnoOnlineda 1 giorno')
    expect(third).toHaveTextContent('Ultimo stato meno di un minuto fa · versione 1.4.0')
    expect(screen.getByText('3 hub · 2 offline')).toBeInTheDocument()
    expect(first).toHaveAttribute('aria-pressed', 'true')
    expect(await screen.findByRole('heading', { name: 'Bar Tre' })).toBeInTheDocument()
    expect(mocks.getVenueHub).toHaveBeenCalledWith('venue-3')

    fireEvent.click(third)

    expect(await screen.findByRole('heading', { name: 'Locale Uno' })).toBeInTheDocument()
    expect(third).toHaveAttribute('aria-pressed', 'true')
    const screens = await card('Schermi associati')
    expect(await within(screens).findByRole('button', { name: 'Scollega lo schermo di Tavolo 1' })).toBeInTheDocument()
    expect(mocks.getVenueHub).toHaveBeenCalledWith('venue-1')
    expect(mocks.listVenueDevices).toHaveBeenCalledWith('venue-1')
    expect(screen.queryByLabelText('Seleziona locale')).not.toBeInTheDocument()
  })

  it('tells the platform admin when no hub has connected yet', async () => {
    mocks.getCurrentSession.mockResolvedValue(session({ role: 'platform_admin', venueIds: [] }))

    renderView()

    expect(await screen.findByText('Nessun hub si è ancora collegato al cloud.')).toBeInTheDocument()
    expect(mocks.getVenueHub).not.toHaveBeenCalled()
  })

  it('shows nothing to monitor to a user without venues and no pairing link without devices:write', async () => {
    mocks.getCurrentSession.mockResolvedValue(session({
      role: 'venue_manager',
      venueIds: [],
      permissions: ['overview:view', 'devices:read'],
    }))

    renderView()

    expect(await screen.findByText(/Nessun locale da monitorare/)).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Genera codice di associazione' })).not.toBeInTheDocument()
    expect(mocks.getVenueHub).not.toHaveBeenCalled()
    expect(mocks.listHubs).not.toHaveBeenCalled()
  })
})
