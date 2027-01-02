// The tournament service runs a Round Robin with at most 32 participants, any format with at most 128.
const MAX_PARTICIPANTS = { ROUND_ROBIN: 32, SINGLE_ELIMINATION: 128 } as const
const MAX_VENUES = 20

export interface TournamentLimitsInput {
  readonly formatType: keyof typeof MAX_PARTICIPANTS
  readonly minParticipants: string
  readonly maxParticipants: string
  readonly startsAt: string
  readonly registrationClosesAt: string
}

/** `<input type="datetime-local">` value, in local time, for an ISO instant. */
export function toDateTimeInput(iso?: string): string {
  if (!iso) return ''
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return ''
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16)
}

/** ISO instant for a `datetime-local` value, undefined when the field is empty. */
export function fromDateTimeInput(value: string): string | undefined {
  return value ? new Date(value).toISOString() : undefined
}

/** The first problem with the limits and the dates of a tournament form, or undefined. */
export function tournamentLimitsError(input: TournamentLimitsInput): string | undefined {
  const limit = MAX_PARTICIPANTS[input.formatType]
  const min = Number(input.minParticipants)
  if (!Number.isInteger(min) || min < 2) return 'I partecipanti minimi devono essere almeno 2.'
  if (min > limit) return `Questo formato ammette al massimo ${limit} partecipanti.`
  if (input.maxParticipants !== '') {
    const max = Number(input.maxParticipants)
    if (!Number.isInteger(max) || max > limit) {
      return `Questo formato ammette al massimo ${limit} partecipanti.`
    }
    if (max < min) return 'I partecipanti massimi non possono essere meno dei minimi.'
  }
  if (input.startsAt && input.registrationClosesAt && input.registrationClosesAt > input.startsAt) {
    return 'Le iscrizioni devono chiudere prima dell’inizio del torneo.'
  }
  return undefined
}

export function tournamentVenuesError(venueIds: readonly string[]): string | undefined {
  if (venueIds.length === 0) return 'Scegli almeno un locale in cui si gioca il torneo.'
  if (venueIds.length > MAX_VENUES) return `Un torneo può coprire al massimo ${MAX_VENUES} locali.`
  return undefined
}
