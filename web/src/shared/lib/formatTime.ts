const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

const relativeTime = new Intl.RelativeTimeFormat('it-IT')

type TimeUnit = 'minute' | 'hour' | 'day'

function largestUnit(milliseconds: number): [number, TimeUnit] {
  if (milliseconds < HOUR) return [Math.floor(milliseconds / MINUTE), 'minute']
  if (milliseconds < DAY) return [Math.floor(milliseconds / HOUR), 'hour']
  return [Math.floor(milliseconds / DAY), 'day']
}

function elapsedMilliseconds(isoTime: string, now: number): number {
  return Math.max(0, now - Date.parse(isoTime))
}

export function formatDateTime(isoTime: string): string {
  return new Date(isoTime).toLocaleString('it-IT', { dateStyle: 'medium', timeStyle: 'short' })
}

export function formatTimeAgo(isoTime: string, now: number): string {
  const milliseconds = elapsedMilliseconds(isoTime, now)
  if (milliseconds < MINUTE) return 'meno di un minuto fa'
  if (milliseconds >= 7 * DAY) return formatDateTime(isoTime)
  const [value, unit] = largestUnit(milliseconds)
  return relativeTime.format(-value, unit)
}

export function formatElapsed(isoTime: string, now: number): string {
  const milliseconds = elapsedMilliseconds(isoTime, now)
  if (milliseconds < MINUTE) return 'meno di un minuto'
  const [value, unit] = largestUnit(milliseconds)
  return new Intl.NumberFormat('it-IT', { style: 'unit', unit, unitDisplay: 'long' }).format(value)
}
