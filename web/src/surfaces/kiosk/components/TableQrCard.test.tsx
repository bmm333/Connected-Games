import { render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { describe, expect, it, vi } from 'vitest'
import type { Table } from '@domain/catalog/TableLookup'
import { TableQrCard } from './TableQrCard'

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
    const qr = screen.getByTitle('QR code del tavolo Tavolo Demo')
    expect(qr.closest('svg')).not.toBeNull()
  })

  it('shows only the code when the build has no player address', async () => {
    show()

    expect(await screen.findByText('DEMO01')).toBeInTheDocument()
    expect(screen.queryByTitle(/QR code del tavolo/)).toBeNull()
  })

  it('shows nothing without the venue or for a table that is not in it', async () => {
    const catalog = show({ venueId: undefined })
    expect(catalog.listTables).not.toHaveBeenCalled()

    show({ tableId: 'another-table' })
    await vi.waitFor(() => expect(screen.queryByText('DEMO01')).toBeNull())
  })
})
