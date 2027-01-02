import { describe, expect, it } from 'vitest'
import { formatDateTime, formatElapsed, formatTimeAgo } from './formatTime'

const now = Date.parse('2027-01-02T15:00:00.000Z')
const before = (milliseconds: number) => new Date(now - milliseconds).toISOString()

describe('formatTimeAgo', () => {
  it.each([
    [0, 'meno di un minuto fa'],
    [59_000, 'meno di un minuto fa'],
    [60_000, '1 minuto fa'],
    [5 * 60_000, '5 minuti fa'],
    [60 * 60_000, '1 ora fa'],
    [3 * 60 * 60_000 + 59 * 60_000, '3 ore fa'],
    [24 * 60 * 60_000, '1 giorno fa'],
    [6 * 24 * 60 * 60_000, '6 giorni fa'],
  ])('shows a time %d ms ago as %s', (milliseconds, text) => {
    expect(formatTimeAgo(before(milliseconds), now)).toBe(text)
  })

  it('shows the date of a time more than a week ago', () => {
    const time = before(8 * 24 * 60 * 60_000)

    expect(formatTimeAgo(time, now)).toBe(formatDateTime(time))
    expect(formatDateTime(time)).toMatch(/dic 2026/)
  })

  it('does not show a time of the cloud a little ahead of the browser as future', () => {
    expect(formatTimeAgo(before(-30_000), now)).toBe('meno di un minuto fa')
  })
})

describe('formatElapsed', () => {
  it.each([
    [30_000, 'meno di un minuto'],
    [60_000, '1 minuto'],
    [45 * 60_000, '45 minuti'],
    [2 * 60 * 60_000, '2 ore'],
    [38 * 24 * 60 * 60_000, '38 giorni'],
  ])('shows %d ms as %s', (milliseconds, text) => {
    expect(formatElapsed(before(milliseconds), now)).toBe(text)
  })
})
