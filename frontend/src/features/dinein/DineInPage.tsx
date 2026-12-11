import type { MessageKey } from '../../i18n/messages'
import { useLocale } from '../../i18n/useLocale'
import { translate } from '../../i18n/engine'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { followReprint, printResultMessage, reprintErrorMessage } from '../../services/manualReprintService'
import { useMenuCatalog } from '../../hooks/useMenuCatalog'
import { Card } from '../../components/ui/Card'
import { useIpadLandscape } from '../../hooks/useIpadLandscape'
import { useTableBoard } from '../../hooks/useTableBoard'
import {
  buildFrontdeskBoardPath,
  buildMenuPath,
  inferFrontdeskWorkstation,
  navigateTo,
  parseMenuRoute,
} from '../frontdesk/navigation'
import { FrontdeskTopNav } from '../frontdesk/components/FrontdeskTopNav'
import { PrintWorkerHealthBanner } from '../frontdesk/components/PrintWorkerHealthBanner'
import { OrderingPage } from '../ordering/OrderingPage'
import { AlloCheckout, PendingTakeouts, type CheckoutTarget } from '../allo/AlloCheckout'
import { money } from '../allo/alloSalesService'
import { TemplatePrintDiagnosticsPanel } from '../owner-admin/TemplatePrintDiagnosticsPanel'
import {
  completeOrder,
  fetchOrderPrintOptions,
  reprintOrderReceipt,
  startOrderPrintJobCoordinator,
  type OrderPrintJobCoordinator,
} from '../../services/orderService'
import type { TableSlot } from '../../types/dinein'
import type { OrderPrintOption } from '../../types/ordering'
import type { PrintJobRecord } from '../../services/printingAdminService'
import { formatSplitSlotLabel } from '../../utils/tableDisplay'
import { useDiningTableDisplay } from '../../hooks/useDiningTableDisplay'
import { requireActiveDiningTable } from '../../services/frontdeskConfigService'
import { DineInSidebar } from './components/DineInSidebar'
import { DineInTopBar } from './components/DineInTopBar'
import { TableGrid } from './components/TableGrid'
import { TableStatusLegend } from './components/TableStatusLegend'
import { useCurrentStore } from '../store/useStoreContext'
import { useAuth } from '../auth/useAuth'
import { useStoreOfflineOrders } from '../offline/useStoreOfflineOrders'
import { type OfflineOrderBadge } from '../offline/offlineOrderStatus'
import { finalizeOfflineOrderRecords } from '../../offline/orderLifecycle'
import {
  cancelOfflineOrder,
  readOfflineOrderState,
  returnOfflineOrderToDraft,
  retryOfflineOrder,
} from '../../offline/offlineOrderActions'

function buildGeneratedTakeoutLabel() {
  const stamp = Date.now().toString().slice(-4)
  const suffix = Math.random().toString(36).slice(2, 4).toUpperCase()
  return `TO-${stamp}${suffix}`
}

function printJobLabel(job: PrintJobRecord) {
  if (job.receipt_type === 'GRAB_UPDATE') {
    return 'Kitchen update ticket'
  }
  if (job.receipt_type === 'FRONTDESK_RECEIPT_UPDATE') {
    return 'Frontdesk update receipt'
  }
  if (job.module_code === 'GRAB') {
    return 'Kitchen ticket'
  }
  if (job.module_code === 'FRONTDESK_RECEIPT') {
    return 'Frontdesk receipt'
  }
  return job.module_code.replaceAll('_', ' ')
}

function printJobReason(job: PrintJobRecord) {
  return job.operator_message ?? job.error_message ?? job.error_code ?? 'Unknown print issue'
}

function buildPostSubmitPrintAttentionMessage(jobs: PrintJobRecord[]) {
  const details = jobs
    .map((job) => `${printJobLabel(job)}: ${printJobReason(job)}`)
    .join(' ')

  return translate('printing.attentionDetails', { details })
}

function OfflineOrdersBanner({
  orders,
  compact = false,
  onOpen,
  onRetry,
  onCheckStatus,
  onCancel,
  busyClientOrderId,
  formatLabel = formatSplitSlotLabel,
}: {
  orders: OfflineOrderBadge[]
  compact?: boolean
  onOpen: (order: OfflineOrderBadge) => void
  onRetry: (order: OfflineOrderBadge) => void
  onCheckStatus: (order: OfflineOrderBadge) => void
  onCancel: (order: OfflineOrderBadge) => void
  busyClientOrderId: string | null
  formatLabel?: (value: string) => string
}) {
  const { t } = useLocale()
  if (!orders.length) return null
  return (
    <section className={`rounded-[20px] border border-[rgba(177,111,21,0.28)] bg-[rgba(220,153,54,0.13)] text-[rgb(112,65,8)] ${compact ? 'px-4 py-3' : 'px-5 py-4'}`}>
      <p className={`${compact ? 'text-[0.9rem]' : 'text-base'} font-black`}>
        {t('order.unconfirmedCount', { count: orders.length })}
      </p>
      <div className="mt-3 space-y-2">
        {orders.map((order) => {
          const isSubmitting = order.state === 'SUBMITTING'
          const canRetry = order.state === 'QUEUED' || order.state === 'FAILED_RETRYABLE'
          const canCancel = order.state === 'LOCAL_DRAFT' || order.state === 'QUEUED'
            || order.state === 'CONFLICT' || order.state === 'FAILED_VALIDATION'
          const busy = busyClientOrderId === order.clientOrderId
          return (
            <div key={order.clientOrderId} className="rounded-[16px] bg-white/65 px-3 py-2.5">
              <div className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs font-bold">
                <span>{order.tableNo ? formatLabel(order.tableNo) : order.contextLabel}</span>
                <span>· {t(`order.local.${order.state}.title` as MessageKey)}</span>
                <span>· {t('order.itemsCount', { count: order.itemCount })}</span>
                {order.lastErrorCode ? <span className="font-semibold">· {order.lastErrorCode}</span> : null}
              </div>
              <div className="mt-2 flex flex-wrap gap-2">
                {isSubmitting ? (
                  <button type="button" disabled={busy} className="min-h-10 rounded-full bg-white px-3 py-1.5 text-xs font-black disabled:opacity-50" onClick={() => onCheckStatus(order)}>
                    {t('order.check')}
                  </button>
                ) : null}
                {order.state === 'LOCAL_DRAFT' || order.state === 'QUEUED' || order.state === 'CONFLICT' || order.state === 'FAILED_VALIDATION' ? (
                  <button type="button" disabled={Boolean(busyClientOrderId)} className="min-h-10 rounded-full bg-[var(--primary)] px-3 py-1.5 text-xs font-black text-white disabled:opacity-50" onClick={() => onOpen(order)}>
                    {order.state === 'LOCAL_DRAFT' ? translate('order.continue') : translate('order.returnEdit')}
                  </button>
                ) : null}
                {order.state === 'FAILED_RETRYABLE' ? (
                  <span className="rounded-full bg-white/70 px-3 py-1.5 text-xs font-black">
                    {t('order.unconfirmedRetry')}
                  </span>
                ) : null}
                {canRetry ? (
                  <button type="button" disabled={busy} className="min-h-10 rounded-full bg-white px-3 py-1.5 text-xs font-black disabled:opacity-50" onClick={() => onRetry(order)}>
                    {t('order.retry')}
                  </button>
                ) : null}
                {canCancel ? (
                  <button type="button" disabled={busy} className="min-h-10 rounded-full px-3 py-1.5 text-xs font-black underline disabled:opacity-50" onClick={() => onCancel(order)}>
                    {t('order.cancelLocal')}
                  </button>
                ) : null}
              </div>
            </div>
          )
        })}
      </div>
    </section>
  )
}

interface DineInPageProps {
  routePath: string
  routeSearch: string
}

export function DineInPage({ routePath, routeSearch }: DineInPageProps) {
  const reprintFollow = useRef<(() => void) | null>(null)
  const { t } = useLocale()
  const { storeId, storeCode, organizationId, presentation } = useCurrentStore()
  const isAllo = storeCode === 'ALLO_NOUILLES_TEST'
  const [checkout, setCheckout] = useState<(CheckoutTarget & {store: number}) | null>(null)
  const selectCheckout = (target: CheckoutTarget) => setCheckout({...target,store:storeId})
  useEffect(() => () => reprintFollow.current?.(), [storeId])
  const { user } = useAuth()
  const isIpadLandscape = useIpadLandscape()
  const workstation = inferFrontdeskWorkstation(routePath)
  const workstationLabel = workstation ? `Menu ${workstation.toUpperCase()}` : null
  const [sidebarCollapsed, setSidebarCollapsed] = useState(isIpadLandscape)
  const [activeOrderingContext, setActiveOrderingContext] = useState<{
    slotLabel: string
    tableLabel: string
    orderType: 'dine_in' | 'pickup'
    pickupLabel: string | null
    workstation: string | null
  } | null>(() => parseMenuRoute(routePath, routeSearch))
  const [submissionMessage, setSubmissionMessage] = useState<string | null>(null)
  const [confirmedPrintOrder, setConfirmedPrintOrder] = useState<{ orderId: number; batchId?: number | null } | null>(null)
  const [printAttentionMessage, setPrintAttentionMessage] = useState<string | null>(null)
  const [printTarget, setPrintTarget] = useState<TableSlot | null>(null)
  const [printOptions, setPrintOptions] = useState<OrderPrintOption[]>([])
  const [printBusy, setPrintBusy] = useState<string | null>(null)
  const [printError, setPrintError] = useState<string | null>(null)
  const [offlineActionBusy, setOfflineActionBusy] = useState<string | null>(null)
  const menuCatalog = useMenuCatalog(storeId, {
    accountId: user?.id ?? null,
    organizationId,
  })
  const printCoordinatorRef = useRef<OrderPrintJobCoordinator | null>(null)
  const printCheckRunIdRef = useRef(0)
  const printOptionsRequestIdRef = useRef(0)
  const tableBoardEnabled = activeOrderingContext == null
  const offlineOrderScope = useMemo(() => (
    user?.id && organizationId
      ? { accountId: user.id, organizationId, storeId }
      : null
  ), [organizationId, storeId, user?.id])
  const offlineOrders = useStoreOfflineOrders(offlineOrderScope, tableBoardEnabled)
  const { formatLabel, baseLabel, rememberTables } = useDiningTableDisplay(storeId, offlineOrderScope)
  const finalizeTerminalOrder = useCallback(async (orderId: number, status: string) => {
    if (!offlineOrderScope) return
    try {
      await finalizeOfflineOrderRecords(offlineOrderScope, orderId, status)
    } catch (storageError) {
      console.error('Unable to finalize local offline order records', orderId, storageError)
    }
  }, [offlineOrderScope])
  const {
    tableSlots,
    statusCounts,
    syncError,
    isLoading: tableBoardLoading,
    isEmpty: tableBoardEmpty,
    isOnline,
    startOrder,
    editOrder,
    endOrder,
    refreshFromBackend,
    refreshTableAfterFinish,
  } = useTableBoard({
    enabled: tableBoardEnabled,
    storeId,
    onOrderTerminal: finalizeTerminalOrder,
    onTablesLoaded: rememberTables,
  })
  const workstationCompact = isIpadLandscape
  const boardPath = buildFrontdeskBoardPath(workstation, storeId)

  const offlineOrderContext = useCallback((order: OfflineOrderBadge) => {
    const slotLabel = order.pickupNo ?? order.tableNo ?? order.contextLabel
    const isPickup = Boolean(order.pickupNo)
    return {
      slotLabel,
      tableLabel: isPickup ? 'Takeout' : slotLabel.split('-')[0] ?? slotLabel,
      orderType: isPickup ? 'pickup' as const : 'dine_in' as const,
      pickupLabel: isPickup ? slotLabel : null,
      workstation,
    }
  }, [workstation])

  const handleOfflineOpen = useCallback(async (order: OfflineOrderBadge) => {
    try {
      if (order.tableNo) await requireActiveDiningTable(storeId, order.tableNo)
      if (offlineOrderScope && order.state !== 'LOCAL_DRAFT') {
        await returnOfflineOrderToDraft(offlineOrderScope, order.clientOrderId)
      }
      navigateTo(buildMenuPath(offlineOrderContext(order), storeId))
    } catch (error) {
      setSubmissionMessage(error instanceof Error ? error.message : translate('common.error'))
    }
  }, [offlineOrderContext, offlineOrderScope, storeId])

  const handleOfflineRetry = useCallback(async (order: OfflineOrderBadge) => {
    if (!offlineOrderScope) return
    setOfflineActionBusy(order.clientOrderId)
    try {
      const result = await retryOfflineOrder(offlineOrderScope, order.clientOrderId)
      if (result?.state === 'SUBMITTED' && result.serverOrderId != null) {
        setSubmissionMessage(translate('order.confirmedNumber', { id: result.serverOrderId }))
        setConfirmedPrintOrder({ orderId: result.serverOrderId, batchId: null })
      }
      await refreshFromBackend({ force: true })
    } catch (error) {
      setSubmissionMessage(error instanceof Error ? error.message : translate('common.error'))
    } finally {
      setOfflineActionBusy(null)
    }
  }, [offlineOrderScope, refreshFromBackend])

  const handleOfflineCheckStatus = useCallback(async (order: OfflineOrderBadge) => {
    if (!offlineOrderScope) return
    setOfflineActionBusy(order.clientOrderId)
    try {
      const state = await readOfflineOrderState(offlineOrderScope, order.clientOrderId)
      setSubmissionMessage(state === 'SUBMITTING'
        ? translate('order.stillConfirming')
        : translate('order.currentState', { state: state ? translate(`order.local.${state}.title` as MessageKey) : translate('order.noneYet') }))
    } finally {
      setOfflineActionBusy(null)
    }
  }, [offlineOrderScope])

  const handleOfflineCancel = useCallback(async (order: OfflineOrderBadge) => {
    if (!offlineOrderScope || !window.confirm(translate('order.cancelLocalConfirm', { name: order.tableNo ? formatLabel(order.tableNo) : order.contextLabel }))) return
    setOfflineActionBusy(order.clientOrderId)
    try {
      await cancelOfflineOrder(offlineOrderScope, order.clientOrderId)
      setSubmissionMessage(translate('order.cancelLocalDone'))
      await refreshFromBackend({ force: true })
    } catch (error) {
      setSubmissionMessage(error instanceof Error ? error.message : translate('common.error'))
    } finally {
      setOfflineActionBusy(null)
    }
  }, [formatLabel, offlineOrderScope, refreshFromBackend])

  const cancelPrintCoordinator = useCallback(() => {
    printCheckRunIdRef.current += 1
    printCoordinatorRef.current?.cancel()
    printCoordinatorRef.current = null
  }, [])

  const updateActiveOrderingContext = useCallback((
    nextContext: typeof activeOrderingContext,
    reason: string,
  ) => {
    void reason
    setActiveOrderingContext(nextContext)
  }, [])

  useEffect(() => {
    setSidebarCollapsed(isIpadLandscape)
  }, [isIpadLandscape])

  useEffect(() => () => {
    cancelPrintCoordinator()
    printOptionsRequestIdRef.current += 1
  }, [cancelPrintCoordinator])

  useEffect(() => {
    cancelPrintCoordinator()
    printOptionsRequestIdRef.current += 1
    setPrintAttentionMessage(null)
    setSubmissionMessage(null)
    setConfirmedPrintOrder(null)
    setPrintTarget(null)
    setPrintOptions([])
    setPrintBusy(null)
    setPrintError(null)
  }, [cancelPrintCoordinator, storeId])

  useEffect(() => {
    const routeContext = parseMenuRoute(routePath, routeSearch)
    updateActiveOrderingContext(routeContext, 'route parsing effect')
  }, [routePath, routeSearch, updateActiveOrderingContext])

  const visibleSlots = useMemo(() => tableSlots, [tableSlots])

  const handleEntrySelect = (slotId: string, selection: 'left' | 'right' | 'full') => {
    const target = startOrder(slotId, selection)
    if (!target) {
      return
    }
    setPrintAttentionMessage(null)
    setSubmissionMessage(null)

    const nextContext = {
      slotLabel: target.slotLabel,
      tableLabel: target.slotLabel.split('-')[0] ?? target.slotLabel,
      orderType: 'dine_in',
      pickupLabel: null,
      workstation,
    } as const
    updateActiveOrderingContext(nextContext, 'entry select')
    navigateTo(buildMenuPath(nextContext, storeId))
  }

  const handleStart = (slotId: string) => {
    const target = startOrder(slotId)
    if (!target) {
      return
    }
    setPrintAttentionMessage(null)
    setSubmissionMessage(null)

    const nextContext = {
      slotLabel: target.slotLabel,
      tableLabel: target.slotLabel.split('-')[0] ?? target.slotLabel,
      orderType: 'dine_in',
      pickupLabel: null,
      workstation,
    } as const
    updateActiveOrderingContext(nextContext, 'start order')
    navigateTo(buildMenuPath(nextContext, storeId))
  }

  const handleEdit = (slotId: string) => {
    const target = editOrder(slotId)
    if (!target) {
      return
    }
    setPrintAttentionMessage(null)
    setSubmissionMessage(null)

    const nextContext = {
      slotLabel: target.slotLabel,
      tableLabel: target.slotLabel.split('-')[0] ?? target.slotLabel,
      orderType: 'dine_in',
      pickupLabel: null,
      workstation,
    } as const
    updateActiveOrderingContext(nextContext, 'edit order')
    navigateTo(buildMenuPath(nextContext, storeId))
  }

  const handleTakeoutEntry = () => {
    setPrintAttentionMessage(null)
    setSubmissionMessage(null)
    const pickupLabel = buildGeneratedTakeoutLabel()
    const nextContext = {
      slotLabel: pickupLabel,
      tableLabel: 'Takeout',
      orderType: 'pickup',
      pickupLabel,
      workstation,
    } as const
    updateActiveOrderingContext(nextContext, 'takeout entry')
    navigateTo(buildMenuPath(nextContext, storeId))
  }

  const handleBackToTables = () => {
    updateActiveOrderingContext(null, 'back to tables')
    navigateTo(boardPath)
    void refreshFromBackend()
  }

  const startPostSubmitPrintCheck = useCallback((orderId: number, updateBatchId?: number | null) => {
    cancelPrintCoordinator()
    setPrintAttentionMessage(null)
    setConfirmedPrintOrder({ orderId, batchId: updateBatchId })
    const runId = printCheckRunIdRef.current + 1
    printCheckRunIdRef.current = runId
    printCoordinatorRef.current = startOrderPrintJobCoordinator({
      storeId,
      orderId,
      updateBatchId,
      onAttention: (attentionJobs) => {
        if (printCheckRunIdRef.current !== runId) return
        setPrintAttentionMessage(buildPostSubmitPrintAttentionMessage(attentionJobs))
      },
      onUnavailable: () => {
        if (printCheckRunIdRef.current !== runId) return
        setPrintAttentionMessage(translate('printing.statusUnavailable'))
      },
    })
  }, [cancelPrintCoordinator, storeId])

  const handleFinish = async (slot: TableSlot) => {
    if (!slot.orderDbId) {
      window.alert(t('order.missingId'))
      return
    }

    if (isAllo) {
      selectCheckout({id: slot.orderDbId, label: slot.displayLabel ?? formatLabel(slot.label), pickup:false})
      return
    }
    const confirmed = window.confirm(
      t('order.finishConfirm'),
    )

    if (!confirmed) {
      return
    }

    try {
      const completedOrder = await completeOrder(slot.orderDbId)
      await finalizeTerminalOrder(completedOrder.id, completedOrder.status)
      setSubmissionMessage(t('order.completedFor', { name: slot.displayLabel ?? formatLabel(slot.label) }))
      await refreshTableAfterFinish(slot.baseTableLabel)

      // Keep one short fallback refresh for read-model lag; realtime and 30s polling handle the rest.
      await new Promise((resolve) => window.setTimeout(resolve, 900))
      await refreshTableAfterFinish(slot.baseTableLabel)
    } catch (error) {
      window.alert(error instanceof Error ? error.message : translate('common.error'))
    }
  }

  const handlePrint = async (slot: TableSlot) => {
    if (!slot.orderDbId) {
      window.alert(t('order.missingId'))
      return
    }
    setPrintTarget(slot)
    setPrintOptions([])
    setPrintError(null)
    const requestId = printOptionsRequestIdRef.current + 1
    printOptionsRequestIdRef.current = requestId
    try {
      const options = await fetchOrderPrintOptions(slot.orderDbId)
      if (printOptionsRequestIdRef.current !== requestId) return
      setPrintOptions(options)
    } catch (error) {
      if (printOptionsRequestIdRef.current === requestId) {
        setPrintError(error instanceof Error ? error.message : translate('common.error'))
      }
    }
  }

  const handleManualReprint = async (option: OrderPrintOption) => {
    const target = printTarget
    const requestId = printOptionsRequestIdRef.current
    if (!target?.orderDbId || !option.available) {
      return
    }
    try {
      setPrintBusy(option.module_code)
      setPrintError(null)
      const result = await reprintOrderReceipt(target.orderDbId, option.module_code)
      if (printOptionsRequestIdRef.current !== requestId) return
      reprintFollow.current?.()
      reprintFollow.current = followReprint(result, job => setSubmissionMessage(printResultMessage(job)))
      setPrintAttentionMessage(null)
      setPrintTarget(null)
    } catch (error) {
      if (printOptionsRequestIdRef.current === requestId) {
        setPrintError(reprintErrorMessage(error))
      }
    } finally {
      if (printOptionsRequestIdRef.current === requestId) {
        setPrintBusy(null)
      }
    }
  }

  const tableBoardContent = tableBoardLoading && visibleSlots.length === 0
    ? (
      <div className="flex min-h-48 items-center justify-center rounded-[24px] bg-white/60 px-5 py-8 text-center font-semibold text-[var(--muted)]">
        {t('tables.loading')}
      </div>
    )
    : tableBoardEmpty && syncError
      ? (
        <div className="flex min-h-48 flex-col items-center justify-center rounded-[24px] border border-[rgba(151,34,34,0.2)] bg-[rgba(151,34,34,0.08)] px-5 py-8 text-center text-[rgb(116,22,22)]">
          <p className="font-semibold">{syncError}</p>
          <button type="button" className="mt-4 min-h-11 rounded-full bg-[var(--primary)] px-5 py-2 font-black text-white" onClick={() => void refreshFromBackend({ force: true })}>
            {t('order.retry')}
          </button>
        </div>
      )
      : tableBoardEmpty
        ? (
          <div className="flex min-h-48 items-center justify-center rounded-[24px] bg-white/60 px-5 py-8 text-center font-semibold text-[var(--muted)]">
            {t('tables.none')}
          </div>
        )
        : (
          <>
            <TableStatusLegend counts={statusCounts} compact={workstationCompact} />
            <TableGrid
              slots={visibleSlots}
              onEntrySelect={handleEntrySelect}
              onStart={handleStart}
              onEdit={handleEdit}
              onPrint={(slot) => void handlePrint(slot)}
              onFinish={(slot) => void handleFinish(slot)}
              compact={workstationCompact}
              offlineOrders={offlineOrders}
              formatLabel={formatLabel}
            />
          </>
        )

  if (activeOrderingContext) {
    return (
      <OrderingPage
        catalog={menuCatalog}
        slotLabel={activeOrderingContext.slotLabel}
        tableLabel={activeOrderingContext.tableLabel}
        tableDisplayName={baseLabel(activeOrderingContext.slotLabel, activeOrderingContext.tableLabel)}
        slotDisplayName={activeOrderingContext.orderType === 'dine_in' ? formatLabel(activeOrderingContext.slotLabel) : activeOrderingContext.slotLabel}
        orderType={activeOrderingContext.orderType}
        pickupLabel={activeOrderingContext.pickupLabel}
        workstationLabel={workstationLabel}
        storeId={storeId}
        onBack={handleBackToTables}
        onDraftCancelled={(slotLabel, tableLabel) => {
          if (activeOrderingContext.orderType === 'dine_in') {
            const seatCode = slotLabel.includes('-') ? (slotLabel.split('-')[1] as 'A' | 'B') : 'full'
            endOrder(tableLabel, seatCode)
          }
          updateActiveOrderingContext(null, 'draft cancelled')
          navigateTo(boardPath)
          void refreshFromBackend()
        }}
        onOrderSubmitted={(slotLabel, _tableLabel, orderId, updateBatchId) => {
          if (isAllo && activeOrderingContext.orderType === 'pickup' && !updateBatchId)
            selectCheckout({id:orderId, label:activeOrderingContext.pickupLabel ?? slotLabel,pickup:true})
          setSubmissionMessage(
            activeOrderingContext.orderType === 'pickup'
              ? t('order.takeoutConfirmedFor', { name: activeOrderingContext.pickupLabel ?? slotLabel })
              : t('order.confirmedFor', { name: formatLabel(slotLabel) }),
          )
          startPostSubmitPrintCheck(orderId, updateBatchId)
          updateActiveOrderingContext(null, 'order submitted')
          navigateTo(boardPath)
          void refreshFromBackend()
        }}
      />
    )
  }

  return (
    <div className="min-h-screen bg-[var(--surface)] text-[var(--on-surface)]">
      {workstationCompact ? (
        <div className="px-3 py-3">
          <div className="mx-auto max-w-none space-y-3">
            <FrontdeskTopNav activeItem={null} />
            <PrintWorkerHealthBanner />
            <DineInTopBar
              onTakeoutClick={handleTakeoutEntry}
              workstationLabel={workstationLabel}
              compact={workstationCompact}
            />

            {isAllo && <PendingTakeouts key={storeId} store={storeId} onSelect={selectCheckout} />}
            {submissionMessage ? (
              <div className={`rounded-[20px] bg-[rgba(97,0,0,0.08)] font-semibold text-[var(--primary)] ${workstationCompact ? 'px-4 py-2.5 text-[0.95rem]' : 'px-5 py-4 text-base'}`}>
                {submissionMessage}
              </div>
            ) : null}

            {presentation?.kitchen_configuration !== 'STATION' && submissionMessage && confirmedPrintOrder ? <TemplatePrintDiagnosticsPanel key={`${storeId}:${confirmedPrintOrder.orderId}:${confirmedPrintOrder.batchId ?? "submit"}`} storeId={storeId} orderId={confirmedPrintOrder.orderId} batchId={confirmedPrintOrder.batchId} poll hideWhenEmpty /> : null}


            {printAttentionMessage ? (
              <div className={`rounded-[20px] border-2 border-[rgba(151,34,34,0.35)] bg-[rgba(151,34,34,0.12)] font-black text-[rgb(116,22,22)] shadow-[0_18px_34px_rgba(151,34,34,0.12)] ${workstationCompact ? 'px-4 py-2.5 text-[0.95rem]' : 'px-5 py-4 text-base'}`}>
                {printAttentionMessage}
              </div>
            ) : null}

            {(syncError && visibleSlots.length > 0) || !isOnline ? (
              <div className="rounded-[20px] border border-[rgba(151,34,34,0.2)] bg-[rgba(151,34,34,0.08)] px-4 py-3 text-[0.92rem] font-semibold text-[rgb(116,22,22)]">
                {syncError ?? t('network.offline')}
                <button type="button" className="ml-3 font-black underline" onClick={() => void refreshFromBackend({ force: true })}>
                  {t('network.reconnect')}
                </button>
              </div>
            ) : null}

            <OfflineOrdersBanner
              orders={offlineOrders}
              formatLabel={formatLabel}
              compact={workstationCompact}
              onOpen={handleOfflineOpen}
              onRetry={(order) => void handleOfflineRetry(order)}
              onCheckStatus={(order) => void handleOfflineCheckStatus(order)}
              onCancel={(order) => void handleOfflineCancel(order)}
              busyClientOrderId={offlineActionBusy}
            />

            <Card tone="base" className={`bg-[rgba(255,255,255,0.36)] shadow-none ring-0 ${workstationCompact ? 'space-y-3 rounded-[24px] p-3.5' : 'space-y-5 rounded-[30px] p-4 md:p-5 xl:p-5'}`}>
              {tableBoardContent}
            </Card>
          </div>
        </div>
      ) : (
        <div
          className={`grid min-h-screen transition-[grid-template-columns] duration-200 ${
            sidebarCollapsed
              ? 'xl:grid-cols-[5.75rem_minmax(0,1fr)]'
              : 'xl:grid-cols-[15.5rem_minmax(0,1fr)] 2xl:grid-cols-[17rem_minmax(0,1fr)]'
          }`}
        >
          <DineInSidebar
            collapsed={sidebarCollapsed}
            compact={false}
            onToggleCollapse={() => setSidebarCollapsed((current) => !current)}
          />

          <div className="px-4 py-4 md:px-5 xl:px-6">
            <div className="mx-auto max-w-[1880px] space-y-5">
              <DineInTopBar
                onTakeoutClick={handleTakeoutEntry}
                workstationLabel={workstationLabel}
              />
              <PrintWorkerHealthBanner />

              {isAllo && <PendingTakeouts key={storeId} store={storeId} onSelect={selectCheckout} />}
              {submissionMessage ? (
                <div className="rounded-[24px] bg-[rgba(97,0,0,0.08)] px-5 py-4 text-base font-semibold text-[var(--primary)]">
                  {submissionMessage}
                </div>
              ) : null}

              {presentation?.kitchen_configuration !== 'STATION' && submissionMessage && confirmedPrintOrder ? <TemplatePrintDiagnosticsPanel key={`${storeId}:${confirmedPrintOrder.orderId}:${confirmedPrintOrder.batchId ?? "submit"}`} storeId={storeId} orderId={confirmedPrintOrder.orderId} batchId={confirmedPrintOrder.batchId} poll hideWhenEmpty /> : null}


              {printAttentionMessage ? (
                <div className="rounded-[24px] border-2 border-[rgba(151,34,34,0.35)] bg-[rgba(151,34,34,0.12)] px-5 py-4 text-base font-black text-[rgb(116,22,22)] shadow-[0_18px_34px_rgba(151,34,34,0.12)]">
                  {printAttentionMessage}
                </div>
              ) : null}

              {(syncError && visibleSlots.length > 0) || !isOnline ? (
                <div className="rounded-[24px] border border-[rgba(151,34,34,0.2)] bg-[rgba(151,34,34,0.08)] px-5 py-4 text-base font-semibold text-[rgb(116,22,22)]">
                  {syncError ?? t('network.offline')}
                  <button type="button" className="ml-3 font-black underline" onClick={() => void refreshFromBackend({ force: true })}>
                    {t('network.reconnect')}
                  </button>
                </div>
              ) : null}

              <OfflineOrdersBanner
                orders={offlineOrders}
                formatLabel={formatLabel}
                onOpen={handleOfflineOpen}
                onRetry={(order) => void handleOfflineRetry(order)}
                onCheckStatus={(order) => void handleOfflineCheckStatus(order)}
                onCancel={(order) => void handleOfflineCancel(order)}
                busyClientOrderId={offlineActionBusy}
              />

              <Card tone="base" className="space-y-5 rounded-[30px] bg-[rgba(255,255,255,0.36)] p-4 md:p-5 xl:p-5 shadow-none ring-0">
                {tableBoardContent}
              </Card>
            </div>
          </div>
        </div>
      )}
      {isAllo && checkout?.store === storeId && <AlloCheckout key={storeId+':'+checkout.id} store={storeId} target={checkout}
        onClose={()=>setCheckout(null)} onPaid={result=>{
          setCheckout(null)
          setSubmissionMessage(t('order.completedFor',{name:checkout.label})+' · '+money(result.payment?.received))
          void finalizeTerminalOrder(result.order.id,result.order.status)
          void refreshFromBackend({force:true})
        }}/>}
      {printTarget ? (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-[rgba(25,20,18,0.36)] p-4" onClick={() => { printOptionsRequestIdRef.current += 1; setPrintTarget(null) }}>
          <div className="w-full max-w-md rounded-[28px] bg-white p-5 shadow-2xl" onClick={(event) => event.stopPropagation()}>
            <div className="flex items-start justify-between gap-4">
              <div>
                <p className="text-sm font-semibold text-[var(--muted)]">{t('printing.fullOrder')}</p>
                <h2 className="mt-1 text-2xl font-extrabold">{printTarget.displayLabel ?? formatLabel(printTarget.label)}</h2>
              </div>
              <button type="button" className="rounded-full px-3 py-2 font-bold" onClick={() => { printOptionsRequestIdRef.current += 1; setPrintTarget(null) }}>{t('common.close')}</button>
            </div>
            {printError ? <div className="mt-4 rounded-[16px] bg-red-50 px-4 py-3 font-semibold text-red-700">{printError}</div> : null}
            <div className="mt-5 space-y-3">
              {printOptions.length ? printOptions.map((option) => (
                <button
                  key={option.module_code}
                  type="button"
                  disabled={!option.available || printBusy != null}
                  className="min-h-14 w-full rounded-[18px] bg-[var(--primary)] px-4 text-left font-bold text-white disabled:bg-stone-200 disabled:text-stone-500"
                  onClick={() => void handleManualReprint(option)}
                >
                  <span>{printBusy === option.module_code ? t('printing.printing') : option.label}</span>
                  {!option.available ? <span className="mt-1 block text-xs font-medium">{option.unavailable_reason}</span> : null}
                </button>
              )) : !printError ? <p className="py-5 text-center text-[var(--muted)]">{t('printing.loadingOptions')}</p> : null}
            </div>
          </div>
        </div>
      ) : null}
    </div>
  )
}
