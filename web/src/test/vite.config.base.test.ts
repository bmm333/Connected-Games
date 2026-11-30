import { describe, expect, it } from 'vitest'
import { createLocalApiProxy, isApiRequest } from '../../vite.config.base'

describe('Vite API routing', () => {
  it('keeps Identity, Match SSE, and Console API requests out of the PWA navigation fallback', () => {
    for (const path of [
      '/api/identity/sessions/guest',
      '/api/match/tables/table-id/live',
      '/api/console/overview',
    ]) {
      expect(isApiRequest({ url: new URL(path, 'https://app.example.test') }))
        .toBe(true)
    }

    expect(isApiRequest({ url: new URL('/lobby', 'https://app.example.test') }))
      .toBe(false)
  })

  it('configures local Identity and Stats proxies with the contract route prefixes', () => {
    expect(createLocalApiProxy({
      IDENTITY_PROXY_TARGET: 'http://127.0.0.1:8101',
      STATS_PROXY_TARGET: 'http://127.0.0.1:8105',
    })).toEqual({
      '/api/identity': {
        target: 'http://127.0.0.1:8101',
        changeOrigin: true,
      },
      '/api/stats': {
        target: 'http://127.0.0.1:8105',
        changeOrigin: true,
      },
    })
  })
})
