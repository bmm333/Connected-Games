import { screen, waitFor } from '@testing-library/react'
import type { ComponentProps } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { ThemeProvider } from '@ui'
import { renderWithProviders } from '../../test/test-utils'
import { KioskRouter } from './router'

function openKiosk(path: string, venueId?: string) {
  window.location.hash = `#${path}`
  const getLeaderboard = vi.fn().mockResolvedValue([])
  const props = { venueId, stats: { getLeaderboard } } as unknown as ComponentProps<typeof KioskRouter>
  renderWithProviders(<ThemeProvider><KioskRouter {...props} /></ThemeProvider>)
}

describe('venue of the kiosk', () => {
  it('is the one of config.json when the address has none', async () => {
    openKiosk('/attract', 'venue-1')

    await waitFor(() => expect(window.location.hash).toBe('#/attract?venueId=venue-1'))
    expect(screen.getAllByRole('link', { name: 'Tornei' })[0]).toHaveAttribute('href', '#/tournaments?venueId=venue-1')
  })

  it('is the one of the address when there is one', () => {
    openKiosk('/attract?venueId=venue-2', 'venue-1')

    expect(window.location.hash).toBe('#/attract?venueId=venue-2')
  })
})
