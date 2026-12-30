import { PersistQueryClientProvider } from '@tanstack/react-query-persist-client'
import { queryClient } from '@shared/api'
import { KioskRouter } from './router'
import type { KioskDependencies } from './composition-root'
import { ThemeProvider } from '@ui'

export function App({ dependencies }: { dependencies: KioskDependencies }) {
  return (
    <PersistQueryClientProvider
      client={queryClient}
      persistOptions={{ persister: dependencies.queryPersister }}
    >
      <ThemeProvider>
        <KioskRouter
          auth={dependencies.auth}
          catalog={dependencies.catalog}
          venueId={dependencies.venueId}
          matches={dependencies.matches}
          lobbies={dependencies.lobbies}
          matchEvents={dependencies.matchEvents}
          stats={dependencies.stats}
          tournaments={dependencies.tournaments}
          storage={dependencies.storage}
        />
      </ThemeProvider>
    </PersistQueryClientProvider>
  )
}

export default App
