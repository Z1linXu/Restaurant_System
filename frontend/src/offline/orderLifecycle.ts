import type { BackendOrderResponse } from '../types/ordering'
import {
  isServerTerminalLocalState,
  publishLocalDraftUpdate,
  resolveLocalDraftWrite,
  type LocalDraftRecord,
  type LocalDraftScope,
  type LocalDraftSubmitState,
} from './localDrafts'
import {
  OFFLINE_STORES,
  openOfflineDatabase,
  requestResult,
  transactionComplete,
} from './offlineDatabase'
import {
  ORDER_OUTBOX_SCHEMA_VERSION,
  publishOrderOutboxUpdate,
  resolveOrderOutboxWrite,
  type OrderOutboxRecord,
} from './orderOutbox'

export type ServerOrderTerminalState = 'COMPLETED' | 'CANCELLED'

export function terminalLocalStateForServerStatus(status: string | null | undefined): ServerOrderTerminalState | null {
  const normalized = status?.trim().toLowerCase()
  if (normalized === 'completed' || normalized === 'closed') return 'COMPLETED'
  if (normalized === 'cancelled' || normalized === 'canceled') return 'CANCELLED'
  return null
}

export function buildTerminalLocalDraft(
  record: LocalDraftRecord,
  terminalState: ServerOrderTerminalState,
  now = new Date(),
): LocalDraftRecord {
  const serverOrderSnapshot = record.serverOrderSnapshot
    ? { ...record.serverOrderSnapshot, status: terminalState.toLowerCase() } as BackendOrderResponse
    : null
  return {
    ...record,
    serverOrderSnapshot,
    items: [],
    submitState: terminalState,
    lastError: null,
    nextRetryAt: null,
    updatedAt: now.toISOString(),
  }
}

export function buildTerminalOrderOutbox(
  record: OrderOutboxRecord,
  terminalState: ServerOrderTerminalState,
  now = new Date(),
): OrderOutboxRecord {
  return {
    ...record,
    state: terminalState,
    nextRetryAt: null,
    lastErrorCode: null,
    lastErrorMessage: null,
    updatedAt: now.toISOString(),
  }
}

function matchesScope(record: LocalDraftScope, scope: LocalDraftScope) {
  return record.accountId === scope.accountId
    && record.organizationId === scope.organizationId
    && record.storeId === scope.storeId
}

export async function finalizeOfflineOrderRecords(
  scope: LocalDraftScope,
  serverOrderId: number,
  serverStatus: string,
) {
  return finalizeOfflineOrderRecordsForStatuses(scope, [{ id: serverOrderId, status: serverStatus }])
}

export async function finalizeOfflineOrderRecordsForStatuses(
  scope: LocalDraftScope,
  statuses: Array<{ id: number; status: string | null }>,
) {
  const terminalStates = new Map<number, ServerOrderTerminalState>()
  for (const { id, status } of statuses) {
    const state = terminalLocalStateForServerStatus(status)
    if (state) terminalStates.set(id, state)
  }
  if (terminalStates.size === 0) return { drafts: 0, outbox: 0 }

  const database = await openOfflineDatabase()
  const transaction = database.transaction(
    [OFFLINE_STORES.localDrafts, OFFLINE_STORES.orderOutbox],
    'readwrite',
  )
  const completed = transactionComplete(transaction)
  const draftStore = transaction.objectStore(OFFLINE_STORES.localDrafts)
  const outboxStore = transaction.objectStore(OFFLINE_STORES.orderOutbox)
  const draftRequest = requestResult<LocalDraftRecord[]>(draftStore.getAll())
  const outboxRequest = requestResult<OrderOutboxRecord[]>(outboxStore.index('byAccountId').getAll(scope.accountId))
  const [drafts, outboxRecords] = await Promise.all([draftRequest, outboxRequest])
  const changedDrafts: LocalDraftRecord[] = []
  const changedOutbox: OrderOutboxRecord[] = []

  for (const record of drafts) {
    const terminalState = record.serverOrderId != null && terminalStates.get(record.serverOrderId)
    if (!terminalState || !matchesScope(record, scope)) continue
    const incoming = buildTerminalLocalDraft(record, terminalState)
    if (resolveLocalDraftWrite(record, incoming) === incoming) {
      draftStore.put(incoming)
      changedDrafts.push(incoming)
    }
  }

  for (const record of outboxRecords) {
    const terminalState = record.serverOrderId != null && terminalStates.get(record.serverOrderId)
    if (!terminalState || record.schemaVersion !== ORDER_OUTBOX_SCHEMA_VERSION || !matchesScope(record, scope)) continue
    const incoming = buildTerminalOrderOutbox(record, terminalState)
    if (resolveOrderOutboxWrite(record, incoming) === incoming) {
      outboxStore.put(incoming)
      changedOutbox.push(incoming)
    }
  }

  await completed
  if (changedDrafts.length) publishLocalDraftUpdate()
  changedOutbox.forEach(publishOrderOutboxUpdate)
  return { drafts: changedDrafts.length, outbox: changedOutbox.length }
}

export function collectServerOrderIds(
  drafts: LocalDraftRecord[],
  outboxRecords: OrderOutboxRecord[],
) {
  const ids = new Set<number>()
  drafts.forEach((record) => {
    if (record.serverOrderId != null && !isServerTerminalLocalState(record.submitState)) {
      ids.add(record.serverOrderId)
    }
  })
  outboxRecords.forEach((record) => {
    if (record.serverOrderId != null && !isServerTerminalLocalState(record.state as LocalDraftSubmitState)) {
      ids.add(record.serverOrderId)
    }
  })
  return [...ids]
}
