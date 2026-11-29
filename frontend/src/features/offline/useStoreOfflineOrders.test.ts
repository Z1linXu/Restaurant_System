import { createElement } from 'react'
import { act, create, type ReactTestRenderer } from 'react-test-renderer'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  createLocalDraftRecord,
  listLocalDraftsForScope,
  LOCAL_DRAFT_UPDATED_EVENT,
  type LocalDraftScope,
} from '../../offline/localDrafts'
import { listOrderOutboxForAccount, ORDER_OUTBOX_UPDATED_EVENT } from '../../offline/orderOutbox'
import { finalizeOfflineOrderRecordsForStatuses } from '../../offline/orderLifecycle'
import { fetchOrderReconciliationStatuses } from '../../services/orderService'
import { useStoreOfflineOrders } from './useStoreOfflineOrders'

vi.mock('../../offline/localDrafts', async (importOriginal) => ({
  ...await importOriginal<typeof import('../../offline/localDrafts')>(),
  listLocalDraftsForScope: vi.fn(),
}))
vi.mock('../../offline/orderOutbox', async (importOriginal) => ({
  ...await importOriginal<typeof import('../../offline/orderOutbox')>(),
  listOrderOutboxForAccount: vi.fn(),
}))
vi.mock('../../offline/orderLifecycle', async (importOriginal) => ({
  ...await importOriginal<typeof import('../../offline/orderLifecycle')>(),
  finalizeOfflineOrderRecordsForStatuses: vi.fn(),
}))
vi.mock('../../services/orderService', () => ({ fetchOrderReconciliationStatuses: vi.fn() }))

const fetchStatuses = vi.mocked(fetchOrderReconciliationStatuses)
const listDrafts = vi.mocked(listLocalDraftsForScope)
const finalize = vi.mocked(finalizeOfflineOrderRecordsForStatuses)
const scope = { accountId: 7, organizationId: 9, storeId: 3 }
const context = { orderType: 'dine_in' as const, slotLabel: '1', tableLabel: '1', tableNo: '1', pickupNo: null }

function linkedDraft(id: number) {
  return {
    ...createLocalDraftRecord(scope, context, 1),
    serverOrderId: id,
    submitState: 'SUBMITTED' as const,
  }
}

let badges: ReturnType<typeof useStoreOfflineOrders>
function Probe({ activeScope = scope, enabled = true }: { activeScope?: LocalDraftScope; enabled?: boolean }) {
  badges = useStoreOfflineOrders(activeScope, enabled)
  return null
}

describe('Frontdesk offline order reconciliation', () => {
  const page = new EventTarget()
  const browser = new EventTarget()
  let renderer: ReactTestRenderer | undefined
  let online: boolean
  let visibility: string

  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    online = true
    visibility = 'visible'
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
    vi.stubGlobal('navigator', { get onLine() { return online } })
    vi.stubGlobal('window', {
      addEventListener: browser.addEventListener.bind(browser),
      removeEventListener: browser.removeEventListener.bind(browser),
      setTimeout,
      clearTimeout,
    })
    vi.stubGlobal('document', {
      addEventListener: page.addEventListener.bind(page),
      removeEventListener: page.removeEventListener.bind(page),
      get visibilityState() { return visibility },
    })
    vi.mocked(listOrderOutboxForAccount).mockResolvedValue([])
    finalize.mockResolvedValue({ drafts: 0, outbox: 0 })
    fetchStatuses.mockResolvedValue([])
  })

  afterEach(async () => {
    await act(async () => { renderer?.unmount() })
    renderer = undefined
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('reads a large backlog in sequential status batches while local edits refresh the badges only', async () => {
    const history = Array.from({ length: 520 }, (_, index) => linkedDraft(index + 1))
    const local = createLocalDraftRecord(scope, context, 1)
    listDrafts.mockResolvedValue(history)
    fetchStatuses.mockResolvedValueOnce([{ id: 1, status: 'completed' }, { id: 9999, status: 'cancelled' }])
    await act(async () => { renderer = create(createElement(Probe, {})) })

    expect(fetchStatuses.mock.calls.map(([, ids]) => ids.length)).toEqual([200, 200, 120])
    expect(fetchStatuses.mock.calls.flatMap(([, ids]) => ids)).toEqual(history.map((r) => r.serverOrderId))
    expect(finalize).toHaveBeenCalledWith(scope, [{ id: 1, status: 'completed' }])
    expect(badges).toEqual([])

    listDrafts.mockResolvedValue([...history, { ...local, items: [{ quantity: 2 } as never] }])
    await act(async () => {
      browser.dispatchEvent(new Event(LOCAL_DRAFT_UPDATED_EVENT))
      browser.dispatchEvent(new Event(ORDER_OUTBOX_UPDATED_EVENT))
      await vi.advanceTimersByTimeAsync(100)
    })
    expect(badges).toEqual([expect.objectContaining({ clientOrderId: local.clientOrderId, itemCount: 2 })])
    expect(fetchStatuses).toHaveBeenCalledTimes(3)
  })

  it('reconciles on reconnect after being offline and coalesces visibility and route-resume events', async () => {
    online = false
    listDrafts.mockResolvedValue([linkedDraft(20)])
    await act(async () => { renderer = create(createElement(Probe, {})) })
    expect(fetchStatuses).not.toHaveBeenCalled()
    online = true
    await act(async () => { browser.dispatchEvent(new Event('online')) })
    expect(fetchStatuses).toHaveBeenCalledTimes(1)
    await act(async () => { renderer?.update(createElement(Probe, { enabled: false })) })
    await act(async () => { renderer?.update(createElement(Probe, { enabled: true })) })
    await act(async () => {
      page.dispatchEvent(new Event('visibilitychange'))
      browser.dispatchEvent(new Event('online'))
      await vi.advanceTimersByTimeAsync(29_999)
    })
    expect(fetchStatuses).toHaveBeenCalledTimes(1)
    await act(async () => { await vi.advanceTimersByTimeAsync(1) })
    expect(fetchStatuses).toHaveBeenCalledTimes(2)
  })

  it('aborts a stale Store read and ignores its response after switching Stores', async () => {
    const next = { ...scope, storeId: 4 }
    let reply!: (value: Awaited<ReturnType<typeof fetchOrderReconciliationStatuses>>) => void
    fetchStatuses.mockReturnValueOnce(new Promise((resolve) => { reply = resolve }))
    listDrafts.mockImplementation(async ({ storeId }) => storeId === scope.storeId ? [linkedDraft(1)] : [])
    await act(async () => { renderer = create(createElement(Probe, {})) })
    const signal = fetchStatuses.mock.calls[0][2]
    await act(async () => { renderer?.update(createElement(Probe, { activeScope: next })) })
    expect(signal.aborted).toBe(true)
    await act(async () => { reply([{ id: 1, status: 'completed' }]) })
    expect(finalize).not.toHaveBeenCalled()
  })
})
