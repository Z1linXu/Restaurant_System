import { act, create, type ReactTestRenderer } from 'react-test-renderer'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { subscribeToFrontdeskOrders } from '../../services/orderService'
import { fetchUberOrders, type UberOrder } from '../../services/uberEatsService'
import { useAuth } from '../auth/useAuth'
import { useUberInbox } from './useUberInbox'

vi.mock('../../services/uberEatsService', () => ({ fetchUberOrders: vi.fn() }))
vi.mock('../../services/orderService', () => ({ subscribeToFrontdeskOrders: vi.fn() }))
vi.mock('../auth/useAuth', () => ({ useAuth: vi.fn() }))

const signedIn: ReturnType<typeof useAuth> = {
  user: {
    id: 10, username: 'tester', full_name: 'Test Frontdesk',
    store_id: 1, organization_id: 1, role_code: 'FRONTDESK',
  },
  sessionMode: 'ONLINE',
  permissions: [],
  features: {},
  loading: false,
  error: null,
  isOfflineRestricted: false,
  isOwner: false,
  isManager: false,
  isFrontdesk: true,
  signIn: async () => { throw new Error('Sign-in is not part of this test') },
  signOut: async () => {},
  refreshMe: async () => {},
}

describe('durable Uber Inbox refresh', () => {
  let renderer: ReactTestRenderer | undefined
  let snapshots: Record<string, ReturnType<typeof useUberInbox>>
  let windowTarget: EventTarget
  let interval: ReturnType<typeof vi.fn<(work: () => void, milliseconds: number) => number>>
  let clearInterval: ReturnType<typeof vi.fn>
  let unsubscribeRealtime: ReturnType<typeof vi.fn<() => void>>

  function Probe({ name = 'a', store }: { name?: string; store: number }) {
    snapshots[name] = useUberInbox(store)
    return null
  }

  beforeEach(() => {
    renderer = undefined
    snapshots = {}
    vi.resetAllMocks()
    vi.mocked(useAuth).mockReturnValue(signedIn)
    unsubscribeRealtime = vi.fn<() => void>()
    vi.mocked(subscribeToFrontdeskOrders).mockReturnValue(unsubscribeRealtime)
    interval = vi.fn(() => 1)
    clearInterval = vi.fn()
    windowTarget = Object.assign(new EventTarget(), { setInterval: interval, clearInterval })
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
    vi.stubGlobal('window', windowTarget)
    vi.stubGlobal('document', Object.assign(new EventTarget(), { hidden: false }))
  })

  afterEach(async () => {
    if (renderer) await act(async () => renderer!.unmount())
    vi.unstubAllGlobals()
  })

  function realtimeHint() {
    vi.mocked(subscribeToFrontdeskOrders).mock.calls.at(-1)?.[1]({ event_type: 'uber.inbox.changed' } as never)
  }

  it('shares one poll and one realtime subscription between the badge and full Inbox', async () => {
    const row = { id: 1, status: 'PENDING' } as UberOrder
    vi.mocked(fetchUberOrders).mockResolvedValue([row])

    await act(async () => {
      renderer = create(<><Probe store={1} /><Probe name="b" store={1} /></>)
    })

    expect(snapshots.a.orders).toEqual([row])
    expect(snapshots.b.orders).toEqual([row])
    expect(fetchUberOrders).toHaveBeenCalledTimes(1)
    expect(interval).toHaveBeenCalledTimes(1)
    expect(subscribeToFrontdeskOrders).toHaveBeenCalledTimes(1)
    await act(async () => interval.mock.calls[0]![0]())
    expect(fetchUberOrders).toHaveBeenCalledTimes(2)
    await act(async () => realtimeHint())
    expect(fetchUberOrders).toHaveBeenCalledTimes(3)

    await act(async () => renderer!.update(<><Probe store={1} /></>))
    expect(unsubscribeRealtime).not.toHaveBeenCalled()
    await act(async () => { renderer!.unmount(); renderer = undefined })
    expect(unsubscribeRealtime).toHaveBeenCalledTimes(1)
    expect(clearInterval).toHaveBeenCalledTimes(1)
    await act(async () => { renderer = create(<Probe store={1} />) })
    expect(fetchUberOrders).toHaveBeenCalledTimes(4)
  })

  it('coalesces realtime hints during a slow read into one follow-up without overlapping', async () => {
    let finish: (rows: UberOrder[]) => void = () => {}
    vi.mocked(fetchUberOrders)
      .mockImplementationOnce(() => new Promise(resolve => { finish = resolve }))
      .mockResolvedValue([{ id: 2 } as UberOrder])
    await act(async () => { renderer = create(<Probe store={1} />) })

    await act(async () => {
      realtimeHint()
      realtimeHint()
      interval.mock.calls[0]![0]()
    })
    expect(fetchUberOrders).toHaveBeenCalledTimes(1)

    await act(async () => finish([{ id: 1 } as UberOrder]))
    expect(fetchUberOrders).toHaveBeenCalledTimes(2)
    expect(snapshots.a.orders).toEqual([{ id: 2 }])
  })

  it('drops previous Store data immediately and aborts if its last consumer leaves', async () => {
    vi.mocked(fetchUberOrders)
      .mockResolvedValueOnce([{ id: 9 } as UberOrder])
      .mockImplementation(() => new Promise(() => {}))
    await act(async () => { renderer = create(<Probe store={1} />) })
    await act(async () => realtimeHint())
    const previousSignal = vi.mocked(fetchUberOrders).mock.calls[1]![1]!

    await act(async () => renderer!.update(<Probe store={2} />))

    expect(previousSignal.aborted).toBe(true)
    expect(snapshots.a.orders).toEqual([])
    expect(snapshots.a.loading).toBe(true)
    expect(fetchUberOrders).toHaveBeenLastCalledWith(2, expect.any(AbortSignal))
  })

  it('does not retain one authenticated workspace’s orders after account change or session expiry', async () => {
    vi.mocked(fetchUberOrders)
      .mockResolvedValueOnce([{ id: 1 } as UberOrder])
      .mockResolvedValueOnce([{ id: 2 } as UberOrder])
    await act(async () => { renderer = create(<Probe store={1} />) })
    expect(snapshots.a.orders).toEqual([{ id: 1 }])

    vi.mocked(useAuth).mockReturnValue({ ...signedIn, user: { ...signedIn.user!, id: 11 } })
    await act(async () => renderer!.update(<Probe store={1} />))
    expect(snapshots.a.orders).toEqual([{ id: 2 }])
    expect(fetchUberOrders).toHaveBeenCalledTimes(2)

    await act(async () => { windowTarget.dispatchEvent(new Event('restaurant-auth-expired')) })
    expect(snapshots.a.orders).toEqual([])
    expect(snapshots.a.loading).toBe(false)
    expect(unsubscribeRealtime).toHaveBeenCalledTimes(2)

    await act(async () => snapshots.a.refresh())
    expect(fetchUberOrders).toHaveBeenCalledTimes(2)
  })
})
