/**
 * The session could not be renewed: the player has to sign in again, and asking again does not help.
 * It is told by name, because the error belongs to the infrastructure.
 */
export function isSessionEndedError(error: unknown): boolean {
  return error instanceof Error && error.name === 'AuthenticationRefreshError'
}
