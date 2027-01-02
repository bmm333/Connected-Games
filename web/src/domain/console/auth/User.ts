export interface User {
  id: string
  name: string
  email: string
  playerId?: string
  organizationId?: string
  venueId?: string
  venueIds?: string[]
  avatar?: string
}
