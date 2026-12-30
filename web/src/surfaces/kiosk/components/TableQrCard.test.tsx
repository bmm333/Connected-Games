import { act, render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import type { Table } from '@domain/catalog/TableLookup'
import type { TableLobbyClient, TableLobbyState } from '@domain/simulator'
import { TableQrCard } from './TableQrCard'

const qr = vi.hoisted(() => ({ value: '' }))
vi.mock('qrcode.react', () => ({
  QRCodeSVG: ({ value, title }: { value: string; title: string }) => {
    qr.value = value
    return <svg><title>{title}</title></svg>
  },
}))

const venueId = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const table: Table = {
  id: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f13',
  venueId,
  name: 'Tavolo Demo',
  code: 'DEMO01',
  gameTypeId: '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f12',
  status: 'FREE',
}

function show(props: Partial<Parameters<typeof TableQrCard>[0]> = {}) {
  const catalog = { listTables: vi.fn().mockResolvedValue([table]) }
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <TableQrCard catalog={catalog} venueId={venueId} tableId={table.id} {...props} />
    </QueryClientProvider>,
  )
  return catalog
}

describe('QR code of the table on the kiosk', () => {
  it('shows the code of the table and a QR code with the full address of the player', async () => {
    const catalog = show({ playerUrl: 'https://play.example.test' })

    expect(await screen.findByText('DEMO01')).toBeInTheDocument()
    expect(catalog.listTables).toHaveBeenCalledWith(venueId)
    const code = screen.getByTitle('QR code del tavolo Tavolo Demo')
    expect(code.closest('svg')).not.toBeNull()
    expect(qr.value).toBe('https://play.example.test/#/table/DEMO01')
  })

  it('shows only the code when the build has no player address', async () => {
    show()

    expect(await screen.findByText('DEMO01')).toBeInTheDocument()
    expect(screen.queryByTitle(/QR code del tavolo/)).toBeNull()
  })

  it('puts the join code in the QR code, redraws it and shows who is seated', async () => {
    let emit: (state: TableLobbyState) => void = () => undefined
    const lobbies: TableLobbyClient = {
      subscribe(_tableId, onState) {
        emit = onState
        return () => undefined
      },
    }
    show({ playerUrl: 'https://play.example.test', lobbies })
    await screen.findByText('DEMO01')

    act(() => emit({ hubOnline: true, lobby: { joinCode: 'one', seats: [] } }))
    expect(qr.value).toBe('https://play.example.test/#/table/DEMO01?join=one')
    expect(screen.getAllByText('Libero')).toHaveLength(2)

    act(() => emit({
      hubOnline: true,
      lobby: { joinCode: 'two', seats: [{ side: 'BLUE', participantId: 'p1', displayName: 'Ada' }] },
    }))
    expect(qr.value).toBe('https://play.example.test/#/table/DEMO01?join=two')
    expect(screen.getByText('Ada').closest('li')).toHaveTextContent('BluAda')

    act(() => emit({ hubOnline: false }))
    expect(screen.queryByTitle(/QR code del tavolo/)).toBeNull()
    expect(screen.getByRole('status')).toHaveTextContent('Il tavolo non è collegato')
    expect(screen.getByText('DEMO01')).toBeInTheDocument()
  })

  it('shows nothing without the venue or for a table that is not in it', async () => {
    const catalog = show({ venueId: undefined })
    expect(catalog.listTables).not.toHaveBeenCalled()

    show({ tableId: 'another-table' })
    await vi.waitFor(() => expect(screen.queryByText('DEMO01')).toBeNull())
  })
})
