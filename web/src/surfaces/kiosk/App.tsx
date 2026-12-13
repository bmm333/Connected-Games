import { PersistQueryClientProvider } from '@tanstack/react-query-persist-client'
import { queryClient } from '@shared/api'
import { KioskRouter } from './router'
import { createKioskDependencies } from './composition-root'
import { ThemeProvider } from '@ui'

const dependencies = createKioskDependencies()

export function App() {
  return (
    <PersistQueryClientProvider
      client={queryClient}
      persistOptions={{ persister: dependencies.queryPersister }}
    >
      <ThemeProvider>
        <KioskRouter
          matches={dependencies.matches}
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
