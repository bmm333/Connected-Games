import { useQueries, useQuery } from '@tanstack/react-query'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'

export function useTournamentPlaces(
  catalog: SimulatorCatalogRepository,
  organizationId: string,
  tableVenueIds: readonly string[],
) {
  const venuesQuery = useQuery({
    queryKey: ['catalog', 'venues', organizationId],
    queryFn: () => catalog.listVenues(organizationId),
    enabled: Boolean(organizationId),
  })
  const venueIds = [...new Set(tableVenueIds)]
  const tablesQueries = useQueries({
    queries: venueIds.map((venueId) => ({
      queryKey: ['catalog', 'venue', venueId, 'tables'],
      queryFn: () => catalog.listTables(venueId),
    })),
  })

  function venueName(venueId: string): string {
    return venuesQuery.data?.find((venue) => venue.id === venueId)?.name ?? venueId
  }

  function placeText(venueId: string, tableId: string): string {
    const table = tablesQueries[venueIds.indexOf(venueId)]?.data?.find((item) => item.id === tableId)
    return `${venueName(venueId)} · ${table?.name ?? tableId}`
  }

  return { venues: venuesQuery.data, venueName, placeText }
}
