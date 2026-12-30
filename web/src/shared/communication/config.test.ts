import { describe, expect, it } from 'vitest'
import { apiUrl, communicationRoutes, identityApiUrl, joinCodeFromQr, playerTableUrl, readCommunicationConfig, tableCodeFromQr } from './config'

describe('communication config', () => {
  it('defaults to mock mode in development and a relative API base', () => {
    expect(readCommunicationConfig({})).toEqual({
      useMocks: true,
      apiBaseUrl: '',
      sseUrl: undefined,
      mqttUrl: undefined,
    })
  })

  it('defaults to real services in production and rejects explicitly enabled mocks', () => {
    expect(readCommunicationConfig({}, true).useMocks).toBe(false)
    expect(() => readCommunicationConfig({ VITE_USE_MOCKS: 'true' }, true))
      .toThrow('VITE_USE_MOCKS must be "false" in production')
  })

  it('reads real service URLs and centralizes contract routes', () => {
    const config = readCommunicationConfig({
      VITE_USE_MOCKS: 'false',
      VITE_API_BASE_URL: 'https://api.example.test/',
      VITE_SSE_URL: 'https://stream.example.test/',
      VITE_MQTT_URL: 'wss://broker.example.test/mqtt',
    })
    expect(config).toEqual({
      useMocks: false,
      apiBaseUrl: 'https://api.example.test',
      sseUrl: 'https://stream.example.test',
      mqttUrl: 'wss://broker.example.test/mqtt',
    })
    expect(apiUrl(config.apiBaseUrl, communicationRoutes.match)).toBe('https://api.example.test/api/match')
    expect(communicationRoutes.mqttMatchEvents('v 1', 't/2', 'm 3'))
      .toBe('venues/v%201/tables/t%2F2/matches/m%203/events')
    expect(communicationRoutes.mqttMatchCompleted).toBe('platform/matches/completed')
  })

  it('reads the venue broker only when both venue and broker URL are set', () => {
    expect(readCommunicationConfig({ VITE_VENUE_MQTT_URL: 'ws://hub.local:9001' }).venue)
      .toBeUndefined()
    expect(readCommunicationConfig({
      VITE_VENUE_ID: 'venue-1',
      VITE_VENUE_MQTT_URL: 'ws://hub.local:9001',
      VITE_VENUE_MQTT_USERNAME: 'kiosk',
    }).venue).toEqual({ venueId: 'venue-1', mqttUrl: 'ws://hub.local:9001', username: 'kiosk' })
    expect(communicationRoutes.mqttTableStatus('venue-1', 'table-1'))
      .toBe('venues/venue-1/tables/table-1/status')
  })

  it('points the QR code of a table at the absolute address of the player surface', () => {
    const { playerUrl } = readCommunicationConfig({ VITE_PLAYER_URL: 'https://play.example.test/#/' })

    expect(playerUrl).toBe('https://play.example.test')
    expect(playerTableUrl(playerUrl!, 'DEMO 01')).toBe('https://play.example.test/#/table/DEMO%2001')
    expect(readCommunicationConfig({}).playerUrl).toBeUndefined()
    expect(() => readCommunicationConfig({ VITE_PLAYER_URL: '/player' })).toThrow('VITE_PLAYER_URL')
    expect(() => readCommunicationConfig({ VITE_PLAYER_URL: 'play.example.test' })).toThrow('VITE_PLAYER_URL')
  })

  it('sends identity to the API base like the other services', () => {
    expect(identityApiUrl({}, '')).toBe('/api/identity')
    expect(identityApiUrl({}, 'https://api.example.test')).toBe('https://api.example.test/api/identity')
    expect(identityApiUrl({ VITE_IDENTITY_API_URL: 'https://id.example.test' }, 'https://api.example.test'))
      .toBe('https://id.example.test')
  })

  it('rejects invalid mock flags instead of silently selecting a mode', () => {
    expect(() => readCommunicationConfig({ VITE_USE_MOCKS: 'yes' }))
      .toThrow('VITE_USE_MOCKS must be "true" or "false"')
  })
})

describe('tableCodeFromQr', () => {
  it.each([
    ['the link of the kiosk', 'https://play.example.test/#/table/belvedere-t1', 'belvedere-t1'],
    ['an encoded code', playerTableUrl('https://play.example.test', 'DEMO 01'), 'DEMO 01'],
    ['a link with something after the code', 'https://play.example.test/#/table/belvedere-t1?from=qr', 'belvedere-t1'],
    ['a code alone', ' belvedere-t1 ', 'belvedere-t1'],
  ])('reads %s', (_case, text, code) => {
    expect(tableCodeFromQr(text)).toBe(code)
  })
})

describe('joinCodeFromQr', () => {
  it.each([
    ['the join code of the link', playerTableUrl('https://play.example.test', 'belvedere-t1', 'a+b'), 'a+b'],
    ['nothing in a link without it', 'https://play.example.test/#/table/belvedere-t1', undefined],
    ['nothing in an empty one', 'https://play.example.test/#/table/belvedere-t1?join=', undefined],
    ['nothing in a code alone', 'belvedere-t1', undefined],
  ])('reads %s', (_case, text, code) => {
    expect(joinCodeFromQr(text)).toBe(code)
  })
})
