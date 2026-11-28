import { useEffect, useRef, useState } from 'react'
import {
  LOCAL_DRAFT_UPDATED_EVENT,
  listLocalDraftsForScope,
  type LocalDraftScope,
} from '../../offline/localDrafts'
import {
  ORDER_OUTBOX_UPDATED_EVENT,
  listOrderOutboxForAccount,
  type OrderOutboxRecord,
} from '../../offline/orderOutbox'
import {
  isActiveOfflineOrderState,
  type OfflineOrderBadge,
} from './offlineOrderStatus'
import { fetchOrderReconciliationStatuses } from '../../services/orderService'
import {
  collectServerOrderIds,
  finalizeOfflineOrderRecordsForStatuses,
} from '../../offline/orderLifecycle'

function itemCount(items: Array<{ quantity: number }>) {
  return items.reduce((total, item) => total + item.quantity, 0)
}

const RECONCILIATION_BATCH_SIZE = 200
const RECONCILIATION_INTERVAL_MS = 30_000

export function useStoreOfflineOrders(scope: LocalDraftScope | null, enabled = true) {
  const [orders, setOrders] = useState<OfflineOrderBadge[]>([])
  const lastServerRead = useRef<{ scopeKey: string; at: number } | null>(null)
  const accountId = scope?.accountId ?? null
  const organizationId = scope?.organizationId ?? null
  const storeId = scope?.storeId ?? null

  useEffect(() => {
    setOrders([])
    if (accountId == null || organizationId == null || storeId == null || !enabled) return
    const activeScope = { accountId, organizationId, storeId }
    const scopeKey = `${accountId}/${organizationId}/${storeId}`
    const abort = new AbortController()
    const readLocalRecords = async () => {
      const [drafts, outbox] = await Promise.all([
        listLocalDraftsForScope(activeScope),
        listOrderOutboxForAccount(accountId),
      ])
      return { drafts, outbox: outbox.filter((record) => (
        record.organizationId === organizationId && record.storeId === storeId
      )) }
    }

    let active = true
    let reloadTimer: number | null = null
    let loadInFlight = false
    let loadPending = false
    let reconciliationInFlight = false
    let reconciliationTimer: number | null = null

    const loadOnce = async () => {
      try {
        const { drafts, outbox } = await readLocalRecords()
        if (!active) return

        const scopedLatestOutbox = outbox
          .reduce((records, record) => {
            const current = records.get(record.clientOrderId)
            if (!current || record.updatedAt.localeCompare(current.updatedAt) >= 0) {
              records.set(record.clientOrderId, record)
            }
            return records
          }, new Map<string, OrderOutboxRecord>())
        const badgesByClientOrderId = new Map<string, OfflineOrderBadge>()

        // The outbox is authoritative for a client id. Building it first prevents a
        // stale draft row from duplicating or resurrecting an outbox row.
        scopedLatestOutbox.forEach((outbox) => {
          if (!isActiveOfflineOrderState(outbox.state)) return
          badgesByClientOrderId.set(outbox.clientOrderId, {
            clientOrderId: outbox.clientOrderId,
            contextLabel: outbox.frozenPayload.table_no ?? outbox.frozenPayload.pickup_no ?? '本机订单',
            tableNo: outbox.frozenPayload.table_no,
            pickupNo: outbox.frozenPayload.pickup_no,
            state: outbox.state,
            itemCount: itemCount(outbox.frozenPayload.items),
            updatedAt: outbox.updatedAt,
            lastErrorCode: outbox.lastErrorCode,
          })
        })

        drafts.forEach((draft) => {
          if (draft.mode !== 'LOCAL_NEW_ORDER' || draft.items.length === 0) return
          if (scopedLatestOutbox.has(draft.clientOrderId)) return
          if (!isActiveOfflineOrderState(draft.submitState)) return
          const current = badgesByClientOrderId.get(draft.clientOrderId)
          if (current && current.updatedAt.localeCompare(draft.updatedAt) > 0) return
          badgesByClientOrderId.set(draft.clientOrderId, {
            clientOrderId: draft.clientOrderId,
            contextLabel: draft.context.tableNo ?? draft.context.pickupNo ?? draft.context.slotLabel,
            tableNo: draft.context.tableNo,
            pickupNo: draft.context.pickupNo,
            state: draft.submitState,
            itemCount: itemCount(draft.items),
            updatedAt: draft.updatedAt,
            lastErrorCode: null,
          })
        })

        const badges = [...badgesByClientOrderId.values()]
        badges.sort((left, right) => right.updatedAt.localeCompare(left.updatedAt))
        setOrders(badges)
      } catch {
        if (active) setOrders([])
      }
    }

    const load = async () => {
      if (!active) return
      if (loadInFlight) {
        loadPending = true
        return
      }
      loadInFlight = true
      try {
        do {
          loadPending = false
          await loadOnce()
        } while (active && loadPending)
      } finally {
        loadInFlight = false
      }
    }
    const scheduleLocalLoad = () => {
      if (reloadTimer != null) window.clearTimeout(reloadTimer)
      reloadTimer = window.setTimeout(() => {
        reloadTimer = null
        void load()
      }, 80)
    }

    const canReconcile = () => active && navigator.onLine && document.visibilityState !== 'hidden'

    const reconcile = async () => {
      reconciliationInFlight = true
      try {
        const { drafts, outbox } = await readLocalRecords()
        if (!canReconcile()) return
        const ids = collectServerOrderIds(drafts, outbox)
        if (ids.length === 0) return
        lastServerRead.current = { scopeKey, at: Date.now() }
        for (let offset = 0; offset < ids.length && canReconcile(); offset += RECONCILIATION_BATCH_SIZE) {
          const batch = ids.slice(offset, offset + RECONCILIATION_BATCH_SIZE)
          const statuses = await fetchOrderReconciliationStatuses(storeId, batch, abort.signal)
          if (!active) return
          const requested = new Set(batch)
          await finalizeOfflineOrderRecordsForStatuses(activeScope, statuses.filter(({ id }) => requested.has(id)))
        }
      } catch {
        // A failed read keeps local records intact. The next resume can retry.
      } finally {
        reconciliationInFlight = false
      }
    }

    const scheduleReconciliation = () => {
      if (!canReconcile() || reconciliationInFlight || reconciliationTimer !== null) return
      const previous = lastServerRead.current
      const wait = previous?.scopeKey === scopeKey
        ? RECONCILIATION_INTERVAL_MS - (Date.now() - previous.at)
        : 0
      if (wait <= 0) {
        void reconcile()
      } else {
        reconciliationTimer = window.setTimeout(() => {
          reconciliationTimer = null
          scheduleReconciliation()
        }, wait)
      }
    }

    const handleResume = () => {
      if (document.visibilityState === 'hidden') return
      scheduleLocalLoad()
      scheduleReconciliation()
    }

    void load()
    scheduleReconciliation()
    window.addEventListener(LOCAL_DRAFT_UPDATED_EVENT, scheduleLocalLoad)
    window.addEventListener(ORDER_OUTBOX_UPDATED_EVENT, scheduleLocalLoad)
    window.addEventListener('online', handleResume)
    document.addEventListener('visibilitychange', handleResume)
    return () => {
      active = false
      abort.abort()
      if (reloadTimer != null) window.clearTimeout(reloadTimer)
      if (reconciliationTimer != null) window.clearTimeout(reconciliationTimer)
      window.removeEventListener(LOCAL_DRAFT_UPDATED_EVENT, scheduleLocalLoad)
      window.removeEventListener(ORDER_OUTBOX_UPDATED_EVENT, scheduleLocalLoad)
      window.removeEventListener('online', handleResume)
      document.removeEventListener('visibilitychange', handleResume)
    }
  }, [accountId, enabled, organizationId, storeId])

  return enabled && accountId != null && organizationId != null && storeId != null ? orders : []
}
