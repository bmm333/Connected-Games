import { describe, expect, it, vi } from 'vitest'
import {
  loadVenueBrokerConfig,
  parseVenueConfigFile,
  venueBrokerUrl,
} from './venueRuntimeConfig'

const VENUE_ID = '018f3f8d-9b22-7a3a-8c5b-1e2a4c6d8f10'
const hub = { hostname: '192.168.1.20' }
const fallback = { venueId: 'from-build', mqttUrl: 'ws://localhost:9001' }

function answer(body: string, init: ResponseInit = {}) {
  return vi.fn<typeof fetch>().mockResolvedValue(new Response(body, {
    status: 200,
    headers: { 'content-type': 'application/json' },
    ...init,
  }))
}

describe('venue runtime configuration', () => {
  it('finds the broker on the host that served the page, on its WebSocket port', () => {
    expect(venueBrokerUrl(hub)).toBe('ws://192.168.1.20:9001')
    expect(venueBrokerUrl({ hostname: 'cg-hub.local' })).toBe('ws://cg-hub.local:9001')
  })

  it('reads the venue and the broker login from config.json', async () => {
    const fetchFn = answer(JSON.stringify({
      venueId: VENUE_ID,
      mqttUsername: 'console',
      mqttPassword: 'secret',
    }))

    await expect(loadVenueBrokerConfig({ fallback, fetchFn, location: hub })).resolves.toEqual({
      venueId: VENUE_ID,
      mqttUrl: 'ws://192.168.1.20:9001',
      username: 'console',
      password: 'secret',
    })
    expect(fetchFn).toHaveBeenCalledWith('./config.json', expect.objectContaining({ cache: 'no-store' }))
  })

  it('lets the file point at another broker', async () => {
    const fetchFn = answer(JSON.stringify({ venueId: VENUE_ID, mqttUrl: 'ws://localhost:9001' }))

    await expect(loadVenueBrokerConfig({ fetchFn, location: hub })).resolves.toMatchObject({
      mqttUrl: 'ws://localhost:9001',
    })
  })

  it('keeps the venue of the build when there is no file', async () => {
    await expect(loadVenueBrokerConfig({
      fallback, location: hub, fetchFn: answer('', { status: 404 }),
    })).resolves.toBe(fallback)
    await expect(loadVenueBrokerConfig({
      fallback,
      location: hub,
      fetchFn: answer('<!doctype html>', { headers: { 'content-type': 'text/html' } }),
    })).resolves.toBe(fallback)
    await expect(loadVenueBrokerConfig({
      fallback, location: hub, fetchFn: vi.fn<typeof fetch>().mockRejectedValue(new TypeError('offline')),
    })).resolves.toBe(fallback)
  })

  it('reports a wrong file and goes on without the venue broker', async () => {
    const report = vi.fn()

    await expect(loadVenueBrokerConfig({
      fallback, location: hub, report, fetchFn: answer('{"venue":"x"}'),
    })).resolves.toBeUndefined()
    await expect(loadVenueBrokerConfig({
      fallback, location: hub, report, fetchFn: answer('not json'),
    })).resolves.toBeUndefined()
    expect(report).toHaveBeenCalledTimes(2)
    expect(report.mock.calls[0][0]).toContain('venueId')
  })

  it('does not leave the page blank when config.json does not answer', async () => {
    const report = vi.fn()
    // Answers only when the request is given up, as a fetch does.
    const hanging = vi.fn<typeof fetch>((_input, init) => new Promise((_resolve, reject) => {
      init?.signal?.addEventListener('abort', () => reject(init.signal?.reason))
    }))

    await expect(loadVenueBrokerConfig({
      fallback, location: hub, report, fetchFn: hanging, timeoutMs: 50,
    })).resolves.toBe(fallback)
    expect(report).toHaveBeenCalledWith('./config.json did not answer in 0.05 s')
  })

  it('refuses values of the wrong type', () => {
    expect(() => parseVenueConfigFile({ venueId: VENUE_ID, mqttPassword: 42 })).toThrow('mqttPassword')
    expect(() => parseVenueConfigFile(null)).toThrow('venueId')
    expect(parseVenueConfigFile({ venueId: ` ${VENUE_ID} `, mqttUsername: '' })).toEqual({
      venueId: VENUE_ID,
      mqttUsername: undefined,
      mqttPassword: undefined,
      mqttUrl: undefined,
    })
  })
})
