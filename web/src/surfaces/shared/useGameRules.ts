import { useQuery } from '@tanstack/react-query'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import { gameRules, type GameRules } from '@domain/catalog/gameRules'

/** The rules of a game from its id. Until the catalog answers, or without it, they are the default ones. */
export function useGameRules(
  catalog: Partial<Pick<SimulatorCatalogRepository, 'listGameTypes'>> | undefined,
): (gameTypeId: string | undefined) => GameRules {
  const gameTypesQuery = useQuery({
    queryKey: ['catalog', 'game-types'],
    queryFn: async () => (await catalog?.listGameTypes?.()) ?? [],
    enabled: Boolean(catalog?.listGameTypes),
  })
  return (gameTypeId) => gameRules(gameTypesQuery.data?.find((game) => game.id === gameTypeId))
}
