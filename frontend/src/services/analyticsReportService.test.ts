import { beforeEach, expect, it, vi } from 'vitest'
import { apiRequest } from './apiClient'
import { clearAnalyticsSummaryCache, fetchAnalyticsSummaries } from './analyticsReportService'

vi.mock('./apiClient', () => ({ apiRequest: vi.fn() }))
const query = { storeId: 1, range: 'today' } as const

beforeEach(() => {
  clearAnalyticsSummaryCache()
  vi.resetAllMocks()
})

it('fetches fresh totals on each live read even with a previous cached result', async () => {
  const summary = (net_sales: number) => ({ sales_daily_summaries: [{ net_sales }] })
  vi.mocked(apiRequest).mockResolvedValueOnce(summary(12)).mockResolvedValueOnce(summary(39.07))
    .mockResolvedValueOnce(summary(19.53))
  await fetchAnalyticsSummaries(query)
  expect(await fetchAnalyticsSummaries(query, 'no-store')).toEqual(summary(39.07))
  expect(await fetchAnalyticsSummaries(query, 'no-store')).toEqual(summary(19.53))
  expect(apiRequest).toHaveBeenLastCalledWith('/api/v1/admin/analytics/summaries?range=today&store_id=1', { cache: 'no-store' })
})

it('keeps the default cache for other stores', async () => {
  vi.mocked(apiRequest).mockResolvedValue({ sales_daily_summaries: [] })
  await Promise.all([fetchAnalyticsSummaries(query), fetchAnalyticsSummaries(query)])
  await fetchAnalyticsSummaries(query)
  expect(apiRequest).toHaveBeenCalledTimes(1)
})
