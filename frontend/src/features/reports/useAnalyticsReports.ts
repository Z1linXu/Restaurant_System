import { useEffect, useMemo, useState } from 'react'
import {
  fetchAnalyticsSummaries,
  type AnalyticsReportRange,
  type AnalyticsSummaryResponse,
} from '../../services/analyticsReportService'
import { fetchPlatformOverview, type PlatformAdminOverview } from '../../services/platformAdminService'
import { toPreviousReportQuery, toReportQuery } from './reportUtils'
import { useCurrentStore } from '../store/useStoreContext'

export interface ReportStoreOption {
  id: string
  label: string
}

export function useAnalyticsReports() {
  const { storeId, storeCode } = useCurrentStore()
  const [overview, setOverview] = useState<PlatformAdminOverview | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [selectedStoreId, setSelectedStoreId] = useState(String(storeId))
  const [selectedRange, setSelectedRange] = useState<AnalyticsReportRange>('today')
  const [compareEnabled, setCompareEnabled] = useState(true)
  const [customStartDate, setCustomStartDate] = useState('')
  const [customEndDate, setCustomEndDate] = useState('')
  const [currentSummary, setCurrentSummary] = useState<AnalyticsSummaryResponse | null>(null)
  const [previousSummary, setPreviousSummary] = useState<AnalyticsSummaryResponse | null>(null)

  useEffect(() => {
    const loadOverview = async () => {
      setError(null)
      try {
        const nextOverview = await fetchPlatformOverview(storeId)
        setOverview(nextOverview)
      } catch (loadError) {
        setError(loadError instanceof Error ? loadError.message : 'Failed to load report scope')
      }
    }

    void loadOverview()
  }, [storeId])

  const organizationId = useMemo(
    () => Number(overview?.organizations?.[0]?.id ?? 1),
    [overview],
  )

  const stores = useMemo<ReportStoreOption[]>(
    () =>
      (overview?.stores ?? []).map((store) => ({
        id: String(store.id),
        label: String(store.name ?? `Store ${store.id}`),
      })),
    [overview],
  )

  useEffect(() => {
    setSelectedStoreId(String(storeId))
  }, [storeId])

  useEffect(() => {
    if (selectedRange !== 'custom' || (customStartDate && customEndDate)) {
      return
    }
    const today = storeCode === 'ALLO_NOUILLES_TEST'
      ? new Intl.DateTimeFormat('sv-SE', {timeZone:'America/Toronto'}).format(new Date())
      : new Date().toISOString().slice(0, 10)
    setCustomStartDate(today)
    setCustomEndDate(today)
  }, [selectedRange, customEndDate, customStartDate, storeCode])

  useEffect(() => {
    if (!overview) {
      return
    }
    if (selectedRange === 'custom' && (!customStartDate || !customEndDate)) {
      return
    }

    const live = storeCode === 'ALLO_NOUILLES_TEST'
    const cache = live ? 'no-store' : 'default'
    let active = true
    let generation = 0
    const loadSummaries = async (silent = false) => {
      const request = ++generation
      if (!silent) setLoading(true)
      setError(null)
      try {
        const currentQuery = toReportQuery({
          organizationId,
          storeId: selectedStoreId,
          range: selectedRange,
          customStartDate,
          customEndDate,
        })
        const previousQuery = toPreviousReportQuery({
          organizationId,
          storeId: selectedStoreId,
          range: selectedRange,
          customStartDate,
          customEndDate,
        })

        const [current, previous] = await Promise.all([
          fetchAnalyticsSummaries(currentQuery, cache),
          compareEnabled ? fetchAnalyticsSummaries(previousQuery, cache) : Promise.resolve(null),
        ])
        if (!active || generation !== request) return
        setCurrentSummary(current)
        setPreviousSummary(previous)
      } catch (loadError) {
        if (!active || generation !== request) return
        setError(loadError instanceof Error ? loadError.message : 'Failed to load analytics summaries')
        setCurrentSummary(null)
        setPreviousSummary(null)
      } finally {
        if (active && generation === request) setLoading(false)
      }
    }

    void loadSummaries()
    if (!live) return () => { active = false }
    const refresh = () => { if (!document.hidden) void loadSummaries(true) }
    const timer = window.setInterval(refresh, 30000)
    window.addEventListener('allo-sales-changed', refresh)
    window.addEventListener('focus', refresh)
    return () => {
      active = false
      window.clearInterval(timer)
      window.removeEventListener('allo-sales-changed', refresh)
      window.removeEventListener('focus', refresh)
    }
  }, [compareEnabled, customEndDate, customStartDate, organizationId, overview, selectedRange, selectedStoreId, storeCode])

  return {
    organizationId,
    stores,
    selectedStoreId,
    setSelectedStoreId,
    selectedRange,
    setSelectedRange,
    compareEnabled,
    setCompareEnabled,
    customStartDate,
    setCustomStartDate,
    customEndDate,
    setCustomEndDate,
    currentSummary,
    previousSummary,
    loading,
    error,
  }
}
