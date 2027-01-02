import createClient from 'openapi-fetch'
import type { SimulatorCatalogRepository } from '@domain/catalog/CatalogRepository'
import type { TableLookup } from '@domain/catalog/TableLookup'
import type { paths } from '@shared/api/generated/catalog'
import { createRetryingFetch } from '@shared/communication/retryingFetch'
import { communicationConfig, communicationRoutes, apiUrl } from '@shared/communication/config'

type TableLookupDto = paths['/tables/by-code/{code}']['get']['responses'][200]['content']['application/json']

function mapTableLookup(dto: TableLookupDto): TableLookup {
  return {
    table: { ...dto.table },
    venue: { ...dto.venue },
    gameType: { ...dto.gameType },
  }
}

export function createCatalogRepository(
  baseUrl = apiUrl(communicationConfig.apiBaseUrl, communicationRoutes.catalog),
  fetcher: typeof fetch = createRetryingFetch(),
  publicFetcher: typeof fetch = fetcher,
): SimulatorCatalogRepository {
  const client = createClient<paths>({ baseUrl, fetch: fetcher })
  const publicClient = publicFetcher === fetcher
    ? client
    : createClient<paths>({ baseUrl, fetch: publicFetcher })

  return {
    async resolveTableByCode(code) {
      const result = await publicClient.GET('/tables/by-code/{code}', {
        params: { path: { code } },
      })

      if (result.error !== undefined) {
        throw new Error(
          `Unable to resolve table code (HTTP ${result.response.status})`,
        )
      }

      return mapTableLookup(result.data)
    },
    async listVenues(organizationId) {
      const result = await client.GET('/venues', {
        params: { query: { organizationId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to list venues (HTTP ${result.response.status})`)
      }
      return result.data
    },
    async getVenue(venueId) {
      const result = await client.GET('/venues/{venueId}', {
        params: { path: { venueId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to load venue (HTTP ${result.response.status})`)
      }
      return result.data
    },
    async listTables(venueId) {
      const result = await client.GET('/venues/{venueId}/tables', {
        params: { path: { venueId } },
      })
      if (result.error !== undefined) {
        throw new Error(`Unable to list venue tables (HTTP ${result.response.status})`)
      }
      return result.data
    },
    async listGameTypes() {
      const result = await client.GET('/game-types')
      if (result.error !== undefined) {
        throw new Error(`Unable to list game types (HTTP ${result.response.status})`)
      }
      return result.data
    },
  }
}
