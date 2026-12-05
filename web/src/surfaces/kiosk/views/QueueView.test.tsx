import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { QueueView } from './QueueView'

describe('QueueView', () => {
  it('does not present an unqueried queue as empty', () => {
    render(
      <MemoryRouter initialEntries={['/queue?tableId=table-1']}>
        <QueueView />
      </MemoryRouter>,
    )

    expect(screen.getByRole('heading', { name: 'Coda non disponibile' })).toBeInTheDocument()
    expect(screen.getByText(/non espone API per leggere o modificare la coda/i)).toBeInTheDocument()
    expect(screen.queryByText(/nessun giocatore in coda/i)).not.toBeInTheDocument()
  })
})
