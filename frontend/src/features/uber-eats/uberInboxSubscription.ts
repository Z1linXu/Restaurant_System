import { ApiRequestError } from '../../services/apiClient'
import { subscribeToFrontdeskOrders } from '../../services/orderService'
import { fetchUberOrders, type UberOrder } from '../../services/uberEatsService'

interface InboxSnapshot {
  orders: UberOrder[]
  loading: boolean
  error: string | null
}

const initialSnapshot: InboxSnapshot = { orders: [], loading: true, error: null }
const disabledSnapshot: InboxSnapshot = { orders: [], loading: false, error: null }
const subscriptions = new Map<string, InboxSubscription>()

function noop() {}

export const disabledUberInbox = {
  subscribe: () => noop,
  getSnapshot: () => disabledSnapshot,
  refresh: noop,
}

/** Share one initial read, polling timer and realtime listener for each authenticated Store. */
class InboxSubscription {
  snapshot = initialSnapshot
  private listeners = new Set<() => void>()
  private active = false
  private expired = false
  private request: AbortController | null = null
  private refreshQueued = false
  private timer: number | undefined
  private unsubscribeRealtime: (() => void) | undefined
  private storeId: number

  constructor(storeId: number) {
    this.storeId = storeId
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    if (!this.active && !this.expired) {
      this.active = true
      void this.load()
      this.timer = window.setInterval(() => {
        if (!document.hidden) void this.load()
      }, 5000)
      this.unsubscribeRealtime = subscribeToFrontdeskOrders(this.storeId, this.refresh)
      document.addEventListener('visibilitychange', this.refreshIfVisible)
      window.addEventListener('online', this.refreshIfVisible)
      window.addEventListener('restaurant-auth-expired', this.expire)
    }

    return () => this.listeners.delete(listener)
  }

  get unused() {
    return this.listeners.size === 0
  }

  stop() {
    this.active = false
    this.refreshQueued = false
    this.request?.abort()
    this.request = null
    if (this.timer !== undefined) window.clearInterval(this.timer)
    this.timer = undefined
    this.unsubscribeRealtime?.()
    this.unsubscribeRealtime = undefined
    document.removeEventListener('visibilitychange', this.refreshIfVisible)
    window.removeEventListener('online', this.refreshIfVisible)
    window.removeEventListener('restaurant-auth-expired', this.expire)
  }

  private publish(snapshot: InboxSnapshot) {
    this.snapshot = snapshot
    this.listeners.forEach(listener => listener())
  }

  private refreshIfVisible = () => {
    if (!document.hidden) this.refresh()
  }

  private expire = () => {
    this.expired = true
    this.stop()
    this.publish({ orders: [], loading: false, error: '登录已过期，请重新登录。' })
  }

  refresh = () => {
    if (!this.active) return
    if (this.request) {
      this.refreshQueued = true
      return
    }
    void this.load()
  }

  private async load() {
    if (!this.active || this.request) return
    const request = new AbortController()
    this.request = request
    try {
      const orders = await fetchUberOrders(this.storeId, request.signal)
      if (this.request === request) this.publish({ orders, loading: false, error: null })
    } catch (error) {
      if (this.request !== request) return
      const denied = error instanceof ApiRequestError && (error.status === 401 || error.status === 403)
      this.publish({
        orders: denied ? [] : this.snapshot.orders,
        loading: false,
        error: error instanceof Error ? error.message : '无法加载 Uber 订单',
      })
    } finally {
      if (this.request === request) {
        this.request = null
        if (this.refreshQueued) {
          this.refreshQueued = false
          void this.load()
        }
      }
    }
  }
}

export function sharedUberInbox(key: string, storeId: number) {
  return {
    subscribe(listener: () => void) {
      let entry = subscriptions.get(key)
      if (!entry) {
        entry = new InboxSubscription(storeId)
        subscriptions.set(key, entry)
      }
      const subscription = entry
      const unsubscribe = subscription.subscribe(listener)
      return () => {
        unsubscribe()
        if (!subscription.unused) return
        queueMicrotask(() => {
          if (!subscription.unused || subscriptions.get(key) !== subscription) return
          subscription.stop()
          subscriptions.delete(key)
        })
      }
    },
    getSnapshot: () => subscriptions.get(key)?.snapshot ?? initialSnapshot,
    refresh: () => subscriptions.get(key)?.refresh(),
  }
}
