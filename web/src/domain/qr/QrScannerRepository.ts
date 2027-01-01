export interface QrScannerRepository {
  isAvailable(): Promise<boolean>
  /** Reads one QR code. The camera is shown in `preview` when there is one. */
  scan(preview?: HTMLVideoElement): Promise<string>
  stop(): Promise<void>
}
