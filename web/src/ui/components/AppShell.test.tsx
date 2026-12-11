import { act, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { AppShell } from './AppShell'

describe('AppShell kiosk network status', () => {
  it('shows offline and online status on the pairing entry point', () => {
    const originalOnline = navigator.onLine
    Object.defineProperty(navigator, 'onLine', { configurable: true, value: false })

    try {
      render(
        <MemoryRouter initialEntries={['/']}>
          <AppShell surface="kiosk" title="Kiosk">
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
})
