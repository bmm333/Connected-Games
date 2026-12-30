import { useEffect, useState } from 'react'
import type { TableLobbyClient, TableLobbyState } from '@domain/simulator'

/** Undefined where there is no venue broker to ask. The caller has a key for each table. */
export function useTableLobby(client: TableLobbyClient | undefined, tableId: string): TableLobbyState | undefined {
  const [state, setState] = useState<TableLobbyState>({ hubOnline: false })
  useEffect(() => client?.subscribe(tableId, setState), [client, tableId])
  return client && state
}
