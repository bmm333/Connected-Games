export type DeviceSurface = 'KIOSK'

export interface PairedDevice {
  readonly id: string
  readonly venueId: string
  readonly tableId: string
  readonly surface: DeviceSurface
  readonly pairedAt: string
  readonly lastSeenAt: string
}

export interface DeviceRepository {
  listVenueDevices(venueId: string): Promise<readonly PairedDevice[]>
  unpairDevice(deviceId: string): Promise<void>
}
