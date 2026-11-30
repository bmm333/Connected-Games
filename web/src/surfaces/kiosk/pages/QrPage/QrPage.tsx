import { QrPage as SharedQrPage } from '@surfaces/shared/pages/QrPage/QrPage'
import { createKioskDependencies } from '../../composition-root'

const dependencies = createKioskDependencies()

export function KioskQrPage() {
  return (
    <SharedQrPage
      surface="kiosk"
      destination="/attract"
      scanner={dependencies.auth.scanner}
      createGuestSession={dependencies.auth.createGuestSession}
      pairDevice={dependencies.auth.pairDevice}
    />
  )
}
