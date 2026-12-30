export interface CommunicationConfig {
  readonly useMocks: boolean
  readonly apiBaseUrl: string
  readonly sseUrl?: string
  readonly mqttUrl?: string
  readonly venue?: VenueBrokerConfig
  // Absolute address of the player surface (CloudFront), for the QR code of a table on the kiosk.
  readonly playerUrl?: string
}

export interface VenueBrokerConfig {
  readonly venueId: string
  readonly mqttUrl: string
  readonly username?: string
  readonly password?: string
}

export const communicationRoutes = {
  catalog: '/api/catalog',
  match: '/api/match',
  stats: '/api/stats',
  tournament: '/api/tournament',
  identity: '/api/identity',
  matchCurrent: (tableId: string) =>
    `/tables/${encodeURIComponent(tableId)}/current-match`,
  matchLive: (tableId: string) =>
    `/tables/${encodeURIComponent(tableId)}/live`,
  mqttMatchEvents: (venueId: string, tableId: string, matchId: string) =>
    `venues/${encodeURIComponent(venueId)}/tables/${encodeURIComponent(tableId)}/matches/${encodeURIComponent(matchId)}/events`,
  mqttHubAck: (venueId: string) =>
    `venues/${encodeURIComponent(venueId)}/hub/ack`,
  mqttHubPresence: (venueId: string) =>
    `venues/${encodeURIComponent(venueId)}/hub/presence`,
  mqttMatchCompleted: 'platform/matches/completed',
  mqttTableCommands: (venueId: string, tableId: string) =>
    `venues/${encodeURIComponent(venueId)}/tables/${encodeURIComponent(tableId)}/commands`,
  mqttTableStatus: (venueId: string, tableId: string) =>
    `venues/${encodeURIComponent(venueId)}/tables/${encodeURIComponent(tableId)}/status`,
  mqttTableLobby: (venueId: string, tableId: string) =>
    `venues/${encodeURIComponent(venueId)}/tables/${encodeURIComponent(tableId)}/lobby`,
} as const

function normalizeBaseUrl(value: string | undefined): string {
  return (value ?? '').replace(/\/+$/, '')
}

// ADR013: the kiosk page comes from the hub, so a relative link would send the phone to the hub.
function parsePlayerUrl(value: string | undefined): string | undefined {
  if (!value) return undefined
  if (!/^https?:\/\/[^/]/i.test(value)) {
    throw new Error('VITE_PLAYER_URL must be an absolute http(s) address, such as https://play.example.com')
  }
  return normalizeBaseUrl(value.replace(/#.*$/, ''))
}

/**
 * The page of a table on the player surface, which uses a hash router: `<player>/#/table/<code>`.
 * With `?join=<joinCode>` the player can also take a seat (ADR026).
 */
export function playerTableUrl(playerUrl: string, tableCode: string, joinCode?: string): string {
  const join = joinCode ? `?join=${encodeURIComponent(joinCode)}` : ''
  return `${playerUrl}/#/table/${encodeURIComponent(tableCode)}${join}`
}

/** The table code in the text of a QR code: the link of `playerTableUrl`, or the code alone. */
export function tableCodeFromQr(text: string): string {
  const code = /#\/table\/([^/?#\s]+)/.exec(text)?.[1]
  if (code === undefined) return text.trim()
  try {
    return decodeURIComponent(code)
  } catch {
    return code
  }
}

/** The join code in the text of a QR code: the one of `playerTableUrl`. */
export function joinCodeFromQr(text: string): string | undefined {
  const query = /#\/table\/[^/?#\s]+\?([^#\s]+)/.exec(text)?.[1]
  return new URLSearchParams(query).get('join') || undefined
}

function parseUseMocks(value: string | undefined, isProduction: boolean): boolean {
  if (value === undefined || value === '') return !isProduction
  if (value === 'true') {
    if (isProduction) {
      throw new Error('VITE_USE_MOCKS must be "false" in production')
    }
    return true
  }
  if (value === 'false') return false
  throw new Error('VITE_USE_MOCKS must be "true" or "false"')
}

export function readCommunicationConfig(
  env: Record<string, string | undefined>,
  isProduction = false,
): CommunicationConfig {
  return {
    useMocks: parseUseMocks(env.VITE_USE_MOCKS, isProduction),
    apiBaseUrl: normalizeBaseUrl(env.VITE_API_BASE_URL),
    sseUrl: env.VITE_SSE_URL ? normalizeBaseUrl(env.VITE_SSE_URL) : undefined,
    mqttUrl: env.VITE_MQTT_URL || undefined,
    playerUrl: parsePlayerUrl(env.VITE_PLAYER_URL),
    venue: env.VITE_VENUE_ID && env.VITE_VENUE_MQTT_URL
      ? {
        venueId: env.VITE_VENUE_ID,
        mqttUrl: env.VITE_VENUE_MQTT_URL,
        username: env.VITE_VENUE_MQTT_USERNAME || undefined,
        password: env.VITE_VENUE_MQTT_PASSWORD || undefined,
      }
      : undefined,
  }
}

export const communicationConfig = readCommunicationConfig(import.meta.env, import.meta.env.PROD)

/** The venue broker of the build (VITE_VENUE_*): none with the mock services. */
export const buildVenueConfig = communicationConfig.useMocks ? undefined : communicationConfig.venue

export function apiUrl(baseUrl: string, path: string): string {
  return `${baseUrl}${path.startsWith('/') ? path : `/${path}`}`
}

/** Identity follows VITE_API_BASE_URL like the other APIs, unless VITE_IDENTITY_API_URL names it on its own. */
export function identityApiUrl(env: Record<string, string | undefined>, apiBaseUrl: string): string {
  return env.VITE_IDENTITY_API_URL || apiUrl(apiBaseUrl, communicationRoutes.identity)
}

export const identityBaseUrl = identityApiUrl(import.meta.env, communicationConfig.apiBaseUrl)

