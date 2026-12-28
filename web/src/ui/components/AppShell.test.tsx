import { act, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { ThemeProvider } from '../theme/ThemeProvider'
import { AppShell } from './AppShell'

describe('AppShell kiosk network status', () => {
  it('shows offline and online status on the pairing entry point', () => {
    const originalOnline = navigator.onLine
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false })

    try {
      render(
        <MemoryRouter initialEntries={['/']}>
          <AppShell surface="kiosk">
            <p>Pairing</p>
          </AppShell>
        </MemoryRouter>,
      )

      expect(screen.getByRole('status')).toHaveTextContent('Offline')
      act(() => {
        Object.defineProperty(navigator, 'onLine', { configurable: true, value: true })
        window.dispatchEvent(new Event('online'))
      })
      expect(screen.getByRole('status')).toHaveTextContent('Online')
    } finally {
      Object.defineProperty(navigator, 'onLine', {
        configurable: true,
        value: originalOnline,
      })
      window.dispatchEvent(new Event(originalOnline ? 'online' : 'offline'))
    }
  })

  it('keeps the statistics route full-bleed while preserving the kiosk network status', () => {
    render(
      <MemoryRouter initialEntries={['/statistics']}>
        <AppShell surface="kiosk">
          <p>Statistics screen</p>
        </AppShell>
      </MemoryRouter>,
    )

    expect(screen.getByText('Statistics screen')).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent(
      navigator.onLine ? 'Online' : 'Offline',
    )
    expect(screen.queryByRole('navigation', { name: 'Navigazione principale' }))
      .not.toBeInTheDocument()
  })
})

describe('AppShell kiosk menu', () => {
  it('keeps the venue on every page', () => {
    render(
      <MemoryRouter initialEntries={['/attract?venueId=venue-1&tableId=table-1']}>
        <ThemeProvider><AppShell surface="kiosk"><p>Home</p></AppShell></ThemeProvider>
      </MemoryRouter>,
    )

    const links = screen.getAllByRole('link')
    expect(links.length).toBeGreaterThan(3)
    for (const link of links) expect(link.getAttribute('href')).toMatch(/\?venueId=venue-1$/)
    expect(screen.queryByRole('link', { name: 'Coda' })).not.toBeInTheDocument()
  })
})
