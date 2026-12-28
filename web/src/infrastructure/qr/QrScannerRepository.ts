import { Capacitor } from '@capacitor/core'
import type { QrScannerRepository as DomainQrScannerRepository } from '@domain/qr/QrScannerRepository'

const SCAN_TIMEOUT_MS = 30_000
// Enough to read a QR code, and small enough to look at every frame on a phone.
const FRAME_WIDTH = 640

type ReadQr = (video: HTMLVideoElement) => Promise<string | undefined>

interface BarcodeDetectorConstructor {
  new (options?: { formats: string[] }): {
    detect(source: ImageBitmapSource): Promise<Array<{ rawValue?: string }>>
  }
}

interface BarcodeDetectorWindow extends Window {
  BarcodeDetector?: BarcodeDetectorConstructor
}

/** Reads with the detector of the browser or, where there is none as in Safari on iPhone, with jsQR. */
async function createReader(): Promise<ReadQr> {
  const Detector = (window as BarcodeDetectorWindow).BarcodeDetector
  if (Detector !== undefined) {
    const detector = new Detector({ formats: ['qr_code'] })
    return async (video) => (await detector.detect(video))[0]?.rawValue
  }

  const { default: jsQR } = await import('jsqr')
  const canvas = document.createElement('canvas')
  const context = canvas.getContext('2d', { willReadFrequently: true })
  if (context === null) throw new Error('Canvas is not available')
  return async (video) => {
    if (video.videoWidth === 0) return undefined
    canvas.width = Math.min(FRAME_WIDTH, video.videoWidth)
    canvas.height = Math.round(video.videoHeight * canvas.width / video.videoWidth)
    context.drawImage(video, 0, 0, canvas.width, canvas.height)
    const { data, width, height } = context.getImageData(0, 0, canvas.width, canvas.height)
    return jsQR(data, width, height)?.data
  }
}

export function createQrScannerRepository(): DomainQrScannerRepository {
  let stream: MediaStream | undefined
  // Every scan has its number: a stopped one finds a different number and ends.
  let currentScan = 0

  function stopCamera() {
    currentScan += 1
    stream?.getTracks().forEach((track) => track.stop())
    stream = undefined
  }

  return {
    // The apps have no scanner plugin yet: there the code is typed by hand.
    isAvailable: async () =>
      !Capacitor.isNativePlatform() &&
      typeof navigator.mediaDevices?.getUserMedia === 'function',
    scan: async (preview) => {
      stopCamera()
      const scan = currentScan
      const read = await createReader()
      const camera = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' } },
      })
      if (scan !== currentScan) {
        camera.getTracks().forEach((track) => track.stop())
        throw new Error('QR scan stopped')
      }
      stream = camera
      try {
        const video = preview ?? document.createElement('video')
        // Without these Safari on iPhone does not play the camera inside the page.
        video.muted = true
        video.setAttribute('playsinline', '')
        video.srcObject = camera
        await video.play()

        const startedAt = Date.now()
        while (scan === currentScan) {
          const value = (await read(video))?.trim()
          if (value) return value
          if (Date.now() - startedAt > SCAN_TIMEOUT_MS) throw new Error('QR scan timed out')
          await new Promise((resolve) => window.requestAnimationFrame(resolve))
        }
        throw new Error('QR scan stopped')
      } finally {
        if (scan === currentScan) stopCamera()
      }
    },
    stop: async () => stopCamera(),
  }
}
