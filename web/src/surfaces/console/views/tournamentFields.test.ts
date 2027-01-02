import { describe, expect, it } from 'vitest'
import { fromDateTimeInput, toDateTimeInput, tournamentLimitsError, tournamentVenuesError } from './tournamentFields'

const valid = {
  formatType: 'SINGLE_ELIMINATION' as const,
  minParticipants: '2',
  maxParticipants: '',
  startsAt: '',
  registrationClosesAt: '',
}

describe('tournamentFields', () => {
  it('round-trips a local date through the datetime-local value', () => {
    const iso = fromDateTimeInput('2027-01-10T20:00')
    expect(iso).toBe(new Date('2027-01-10T20:00').toISOString())
    expect(toDateTimeInput(iso)).toBe('2027-01-10T20:00')
    expect(fromDateTimeInput('')).toBeUndefined()
    expect(toDateTimeInput(undefined)).toBe('')
  })

  it('accepts limits and dates the service accepts', () => {
    expect(tournamentLimitsError(valid)).toBeUndefined()
    expect(tournamentLimitsError({ ...valid, maxParticipants: '128' })).toBeUndefined()
  })

  it('rejects limits and dates the service would refuse', () => {
    expect(tournamentLimitsError({ ...valid, minParticipants: '1' })).toMatch(/almeno 2/)
    expect(tournamentLimitsError({ ...valid, formatType: 'ROUND_ROBIN', minParticipants: '33' }))
      .toMatch(/al massimo 32/)
    expect(tournamentLimitsError({ ...valid, maxParticipants: '129' })).toMatch(/al massimo 128/)
    expect(tournamentLimitsError({ ...valid, minParticipants: '8', maxParticipants: '4' }))
      .toMatch(/meno dei minimi/)
    expect(tournamentLimitsError({
      ...valid,
      startsAt: '2027-01-10T20:00',
      registrationClosesAt: '2027-01-10T21:00',
    })).toMatch(/chiudere prima/)
  })

  it('asks for one to twenty venues', () => {
    expect(tournamentVenuesError(['venue-1'])).toBeUndefined()
    expect(tournamentVenuesError(['venue-1', 'venue-2'])).toBeUndefined()
    expect(tournamentVenuesError([])).toMatch(/almeno un locale/)
    expect(tournamentVenuesError(Array.from({ length: 21 }, (_, index) => `venue-${index}`)))
      .toMatch(/al massimo 20 locali/)
  })
})
