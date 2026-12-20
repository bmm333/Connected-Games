import { QrPage as SharedQrPage } from '@surfaces/shared/pages/QrPage/QrPage'
import type { KioskDependencies } from '../../composition-root'

export function KioskQrPage({ auth }: { auth: KioskDependencies['auth'] }) {
  return (
    <SharedQrPage
      surface="kiosk"
      destination="/attract"
      scanner={auth.scanner}
      createGuestSession={auth.createGuestSession}
      pairDevice={auth.pairDevice}
    />
  )
}
