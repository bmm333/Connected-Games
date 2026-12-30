/// <reference types="vitest/config" />
import type { Plugin, UserConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { VitePWA } from 'vite-plugin-pwa'
import path from 'node:path'
import { loadEnv } from 'vite'

const r = (...parts: string[]) => path.resolve(import.meta.dirname, 'src', ...parts)
// The live stream (SSE) never goes in the cache: a stored copy would replay old events as live.
export const isApiRequest = ({ url }: { url: URL }) =>
  /^\/api\/(?!match\/tables\/[^/]+\/live\/?$)(?:auth|catalog|games|identity|match|stats|tournament|tournaments)(?:\/|$)/i.test(url.pathname)

const MODULES = ['catalog', 'identity', 'match', 'stats', 'tournament'] as const
const LAYERS  = ['domain', 'application', 'adapters', 'ui'] as const

const moduleAliases = Object.fromEntries(
  MODULES.flatMap(mod =>
    LAYERS.map(layer => [`@${mod}/${layer}`, r('modules', mod, layer)])
  )
)

export const SHARED_ALIASES = {
  ...moduleAliases,
  '@domain':         r('domain'),
  '@domain/':        r('domain') + path.sep,
  '@use-cases':      r('use-cases'),
  '@use-cases/':     r('use-cases') + path.sep,
  '@infrastructure': r('infrastructure'),
  '@infrastructure/': r('infrastructure') + path.sep,
  '@ui':             r('ui'),
  '@ui/':            r('ui') + path.sep,
  '@shared/api':      r('shared', 'api'),
  '@shared/communication': r('shared', 'communication'),
  '@shared/lib':      r('shared', 'lib'),
  '@shared/offline':  r('shared', 'offline'),
  '@shared/realtime': r('shared', 'realtime'),
  '@shared/ui':       r('shared', 'ui'),
  '@app':             r('app'),
  '@surfaces':        r('surfaces'),
}

export function createLocalApiProxy(env: Record<string, string | undefined>) {
  return {
    ...(env.CATALOG_PROXY_TARGET
      ? {
        '/api/catalog': {
          target: env.CATALOG_PROXY_TARGET,
          changeOrigin: true,
        },
      }
      : {}),
    ...(env.MATCH_PROXY_TARGET
      ? {
        '/api/match': {
          target: env.MATCH_PROXY_TARGET,
          changeOrigin: true,
        },
      }
      : {}),
    ...(env.IDENTITY_PROXY_TARGET
      ? {
        '/api/identity': {
          target: env.IDENTITY_PROXY_TARGET,
          changeOrigin: true,
        },
      }
      : {}),
    ...(env.STATS_PROXY_TARGET
      ? {
        '/api/stats': {
          target: env.STATS_PROXY_TARGET,
          changeOrigin: true,
        },
      }
      : {}),
    ...(env.TOURNAMENT_PROXY_TARGET
      ? {
        '/api/tournament': {
          target: env.TOURNAMENT_PROXY_TARGET,
          changeOrigin: true,
        },
      }
      : {}),
  }
}

export type SurfaceName = 'player' | 'kiosk' | 'console'

interface SurfaceMeta {
  title: string
  shortName: string
  description: string
  port: number
}

const SURFACE_METAS: Record<SurfaceName, SurfaceMeta> = {
  player: {
    title: 'Partita - Player',
    shortName: 'PartitaPlayer',
    description: 'Gaming app per giocatori Connected Games',
    port: 5173,
  },
  kiosk: {
    title: 'Partita - Kiosk & Arena',
    shortName: 'PartitaKiosk',
    description: 'Totem e display arena per Connected Games',
    port: 5174,
  },
  console: {
    title: 'Partita - Admin Console',
    shortName: 'PartitaConsole',
    description: 'Pannello di controllo e gestione tornei',
    port: 5175,
  },
}

// ADR013: the kiosk and the console are served by the hub of the venue, over HTTP, under /kiosk/ and /console/.
const HUB_SURFACES: readonly SurfaceName[] = ['kiosk', 'console']

/** What a build of a hub surface lacks: an address that is not absolute would go to the Pi, not to AWS. */
export function hubBuildProblems(surface: SurfaceName, env: Record<string, string | undefined>): string[] {
  if (!HUB_SURFACES.includes(surface) || env.VITE_USE_MOCKS === 'true') return []
  const problems: string[] = []
  const https = (value: string | undefined) => /^https:\/\/[^/]/i.test(value ?? '')
  if (!https(env.VITE_API_BASE_URL)) problems.push('VITE_API_BASE_URL is not an https:// address')
  if (env.VITE_SSE_URL && !https(env.VITE_SSE_URL)) problems.push('VITE_SSE_URL is not an https:// address')
  if (surface === 'kiosk' && !env.VITE_PLAYER_URL) {
    problems.push('VITE_PLAYER_URL is not set: the kiosk shows no QR code')
  } else if (surface === 'kiosk' && !https(env.VITE_PLAYER_URL)) {
    problems.push('VITE_PLAYER_URL is not an https:// address: the player is on CloudFront')
  }
  return problems
}

function hubBuildCheck(surface: SurfaceName): Plugin {
  return {
    name: 'connected-games-hub-build-check',
    apply: 'build',
    configResolved(config) {
      for (const problem of hubBuildProblems(surface, config.env)) {
        config.logger.warn(`[${surface}] ${problem} (ADR013: this page is served by the hub)`)
      }
    },
  }
}

export function createSurfaceConfig(surface: SurfaceName): UserConfig {
  const env = loadEnv('development', import.meta.dirname, '')
  const meta = SURFACE_METAS[surface]
  const surfaceRoot = path.resolve(import.meta.dirname, 'src/surfaces', surface)
  const distOutDir = path.resolve(import.meta.dirname, 'dist', surface)
  const publicPath = path.resolve(import.meta.dirname, 'public')

  return {
    root: surfaceRoot,
    // The hub serves these pages under a folder of its own: every address in them must be relative.
    base: HUB_SURFACES.includes(surface) ? './' : '/',
    envDir: import.meta.dirname,
    publicDir: publicPath,
    // The three dev servers run together: with one cache they overwrite the dependencies of each other.
    cacheDir: path.resolve(import.meta.dirname, 'node_modules/.vite', surface),

    resolve: {
      alias: SHARED_ALIASES,
    },

    server: {
      port: meta.port,
      proxy: createLocalApiProxy(env),
    },

    preview: {
      proxy: createLocalApiProxy(env),
    },

    build: {
      outDir: distOutDir,
      emptyOutDir: true,
    },

    plugins: [
      hubBuildCheck(surface),
      react(),
      tailwindcss(),
      VitePWA({
        registerType: 'autoUpdate',
        includeAssets: [
          'favicon.ico',
          'favicon.svg',
          'apple-touch-icon-180x180.png',
          'maskable-icon-512x512.png',
          'icons.svg',
        ],
        manifest: {
          id: `/${surface}/`,
          name: meta.title,
          short_name: meta.shortName,
          description: meta.description,
          lang: 'it',
          start_url: './',
          scope: './',
          display: 'standalone',
          orientation: surface === 'player' ? 'portrait-primary' : 'any',
          background_color: '#0a0a0c',
          theme_color: '#0a0a0c',
          icons: [
            {
              src: 'pwa-64x64.png',
              sizes: '64x64',
              type: 'image/png',
            },
            {
              src: 'pwa-192x192.png',
              sizes: '192x192',
              type: 'image/png',
            },
            {
              src: 'pwa-512x512.png',
              sizes: '512x512',
              type: 'image/png',
            },
            {
              src: 'maskable-icon-512x512.png',
              sizes: '512x512',
              type: 'image/png',
              purpose: 'maskable',
            },
          ],
        },
        workbox: {
          globPatterns: ['**/*.{js,css,html,ico,png,svg,woff2}'],
          cleanupOutdatedCaches: true,
          navigateFallback: 'index.html',
          navigateFallbackDenylist: [/^\/api\//, /^\/ws\//, /^\/mqtt\//],
          runtimeCaching: [
            {
              urlPattern: isApiRequest,
              handler: 'NetworkFirst',
              options: {
                cacheName: `${surface}-api-read-cache`,
                networkTimeoutSeconds: 3,
                cacheableResponse: { statuses: [0, 200] },
                expiration: {
                  maxEntries: 50,
                  maxAgeSeconds: 60 * 60 * 24,
                },
              },
            },
          ],
        },
      }),
    ],

    test: {
      environment: 'jsdom',
      globals: true,
      setupFiles: [path.resolve(import.meta.dirname, 'src/test/setup.ts')],
      include: [path.resolve(import.meta.dirname, 'src/**/*.{test,spec}.{ts,tsx}')],
    },
  }
}
