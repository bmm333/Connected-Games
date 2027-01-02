import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { TournamentRepository } from '@domain/tournament/TournamentRepository'
import { TournamentCreateForm } from './TournamentCreateForm'

function renderForm({
  createTournament = vi.fn().mockResolvedValue({ id: 'cup' }),
  managedVenueIds,
}: {
  createTournament?: TournamentRepository['createTournament']
  managedVenueIds?: readonly string[]
} = {}) {
  const catalog = {
    listGameTypes: vi.fn().mockResolvedValue([{ id: 'game-type-1', name: 'Calcio balilla' }]),
    listVenues: vi.fn().mockResolvedValue([
      { id: 'venue-1', name: 'Bar Belvedere', city: 'Milano', type: 'PUBLIC' },
      { id: 'venue-2', name: 'Bar Centrale', city: 'Roma', type: 'PUBLIC' },
    ]),
  } as unknown as SimulatorCatalogRepository
  const tournaments = { createTournament } as unknown as TournamentRepository
  const onCreated = vi.fn()
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <ThemeProvider>
        <TournamentCreateForm
          tournaments={tournaments}
          catalog={catalog}
          organizationId="organization-1"
          managedVenueIds={managedVenueIds}
          onCreated={onCreated}
          onCancel={vi.fn()}
        />
      </ThemeProvider>
    </QueryClientProvider>,
  )
  return { catalog, createTournament, onCreated }
}

async function fillRequiredFields() {
  fireEvent.change(await screen.findByLabelText('Tipologia di gioco'), { target: { value: 'game-type-1' } })
  fireEvent.change(screen.getByLabelText('Nome torneo'), { target: { value: 'Coppa dei due bar' } })
}

describe('TournamentCreateForm', () => {
  it('creates a tournament over two venues of the organization', async () => {
    const { catalog, createTournament, onCreated } = renderForm()

    fireEvent.click(await screen.findByLabelText('Bar Belvedere · Milano'))
    fireEvent.click(screen.getByLabelText('Bar Centrale · Roma'))
    await fillRequiredFields()
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    await waitFor(() => expect(createTournament).toHaveBeenCalledWith(
      expect.objectContaining({
        organizationId: 'organization-1',
        venueIds: ['venue-1', 'venue-2'],
        gameTypeId: 'game-type-1',
        name: 'Coppa dei due bar',
      }),
      expect.any(String),
    ))
    expect(catalog.listVenues).toHaveBeenCalledWith('organization-1')
    expect(onCreated).toHaveBeenCalledWith('cup')
  })

  it('asks for at least one venue', async () => {
    const { createTournament } = renderForm()

    await screen.findByLabelText('Bar Belvedere · Milano')
    await fillRequiredFields()
    fireEvent.click(screen.getByRole('button', { name: 'Crea bozza' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Scegli almeno un locale in cui si gioca il torneo.')
    expect(createTournament).not.toHaveBeenCalled()
  })

  it('tells a manager without venues in the organization why there is nothing to choose', async () => {
    renderForm({ managedVenueIds: ['venue-of-another-organization'] })

    expect(await screen.findByText('Non gestisci nessun locale di questa organizzazione.')).toBeInTheDocument()
    expect(screen.queryByRole('checkbox', { name: /Bar/ })).not.toBeInTheDocument()
  })
})
