import { useQuery } from '@tanstack/react-query'
import { useConsoleDependencies } from '../dependencies'

export function useConsoleCatalogTables() {
  const { catalog } = useConsoleDependencies()

  return useQuery({
    queryKey: ['catalog', 'console', 'venue-tables'],
    queryFn: async () => {
      const venues = await catalog.listVenues()
      const tablesByVenue = await Promise.all(
        venues.map(async (venue) => ({
          venue,
          tables: await catalog.listTables(venue.id),
        })),
      )
      return {
        venues,
        tables: tablesByVenue.flatMap(({ venue, tables }) => (
          tables.map((table) => ({ venue, table }))
        )),
      }
    },
    staleTime: 30_000,
  })
}
