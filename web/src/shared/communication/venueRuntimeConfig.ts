import type { VenueBrokerConfig } from './config'

// ADR013: the kiosk and the console are served by the hub of the venue, so one build serves every venue.
// What changes from a venue to the next is in a config.json next to index.html, read when the page starts:
//   { "venueId": "<uuid>", "mqttUsername": "kiosk", "mqttPassword": "..." }
// The broker of the venue is on the machine that served the page, on its WebSocket port.

export const VENUE_CONFIG_FILE = './config.json'
export const VENUE_BROKER_WS_PORT = 9001
// The file is on the machine that served the page: if it does not answer in this time, it never will.
export const VENUE_CONFIG_TIMEOUT_MS = 5000

export interface VenueConfigFile {
  readonly venueId: string
  readonly mqttUsername?: string
  readonly mqttPassword?: string
  // Only to point a page at a broker that is not on its own machine, as in development.
  readonly mqttUrl?: string
}

/** The broker of the venue, on the host that served the page: `ws://` because the hub has no certificate. */
export function venueBrokerUrl(location: Pick<Location, 'hostname'>): string {
  return `ws://${location.hostname}:${VENUE_BROKER_WS_PORT}`
}

const optionalString = (value: unknown): value is string | undefined =>
  value === undefined || typeof value === 'string'

export function parseVenueConfigFile(value: unknown): VenueConfigFile {
  const file = (typeof value === 'object' && value !== null ? value : {}) as Record<string, unknown>
  if (typeof file.venueId !== 'string' || file.venueId.trim() === '') {
    throw new Error(`${VENUE_CONFIG_FILE} must have a "venueId"`)
  }
  for (const key of ['mqttUsername', 'mqttPassword', 'mqttUrl'] as const) {
    if (!optionalString(file[key])) throw new Error(`${VENUE_CONFIG_FILE}: "${key}" must be a string`)
  }
  return {
    venueId: file.venueId.trim(),
    mqttUsername: (file.mqttUsername as string | undefined) || undefined,
    mqttPassword: (file.mqttPassword as string | undefined) || undefined,
    mqttUrl: (file.mqttUrl as string | undefined) || undefined,
  }
}

export function toVenueBrokerConfig(
  file: VenueConfigFile,
  location: Pick<Location, 'hostname'>,
): VenueBrokerConfig {
  return {
    venueId: file.venueId,
    mqttUrl: file.mqttUrl ?? venueBrokerUrl(location),
    username: file.mqttUsername,
    password: file.mqttPassword,
  }
}

/**
 * Reads the venue of the page from config.json. Without the file (the development server, a page not served by a
 * hub) it keeps the venue of the build, from VITE_VENUE_*. A file that is there but wrong is an error of the
 * installation: it is reported and the page goes on without the venue broker. A file that does not answer is
 * reported too, and the page goes on with the venue of the build instead of staying blank.
 */
export async function loadVenueBrokerConfig({
  fallback,
  fetchFn = fetch,
  location = window.location,
  // A wrong config.json is an error of the installation: the staff of the hub must see it in the console.
  // eslint-disable-next-line no-console
  report = console.warn,
  timeoutMs = VENUE_CONFIG_TIMEOUT_MS,
}: {
  fallback?: VenueBrokerConfig
  fetchFn?: typeof fetch
  location?: Pick<Location, 'hostname'>
  report?: (message: string) => void
  timeoutMs?: number
} = {}): Promise<VenueBrokerConfig | undefined> {
  const signal = AbortSignal.timeout(timeoutMs)
  const timedOut = () => {
    report(`${VENUE_CONFIG_FILE} did not answer in ${timeoutMs / 1000} s`)
    return fallback
  }
  let response: Response
  try {
    response = await fetchFn(VENUE_CONFIG_FILE, {
      cache: 'no-store',
      headers: { Accept: 'application/json' },
      signal,
    })
  } catch {
    return signal.aborted ? timedOut() : fallback
  }
  // The Vite development server answers a missing file with index.html: that is "no file" too.
  const contentType = response.headers.get('content-type') ?? ''
  if (!response.ok || contentType.includes('text/html')) return fallback

  try {
    return toVenueBrokerConfig(parseVenueConfigFile(await response.json()), location)
  } catch (error) {
    if (signal.aborted) return timedOut()
    report(`Venue configuration ignored: ${error instanceof Error ? error.message : String(error)}`)
    return undefined
  }
}
