import '@fontsource-variable/inter'
import '@ui'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '../../index.css'
import { buildVenueConfig, communicationConfig } from '@shared/communication/config'
import { loadVenueBrokerConfig } from '@shared/communication/venueRuntimeConfig'
import { App } from './App'
import { createConsoleDependencies } from './composition-root'

// ADR013: the page is served by the hub of the venue, which says in config.json which venue it is.
async function start(rootElement: HTMLElement) {
  const venue = communicationConfig.useMocks
    ? undefined
    : await loadVenueBrokerConfig({ fallback: buildVenueConfig })
  createRoot(rootElement).render(
    <StrictMode>
      <App dependencies={createConsoleDependencies(venue)} />
    </StrictMode>
  )
}

const rootElement = document.getElementById('root')
if (rootElement) void start(rootElement)
