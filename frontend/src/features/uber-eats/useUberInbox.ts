import { useMemo, useSyncExternalStore } from 'react'
import { useAuth } from '../auth/useAuth'
import { disabledUberInbox, sharedUberInbox } from './uberInboxSubscription'

export function useUberInbox(storeId: number | undefined) {
  const { user, sessionMode, permissions, features } = useAuth()
  const key = storeId && user && sessionMode === 'ONLINE'
    ? JSON.stringify([
        storeId, user.id, user.organization_id, user.role_code, [...permissions].sort(),
        Object.entries(features).sort(([left], [right]) => left.localeCompare(right)),
      ])
    : null
  const inbox = useMemo(
    () => key && storeId ? sharedUberInbox(key, storeId) : disabledUberInbox,
    [key, storeId],
  )
  const snapshot = useSyncExternalStore(inbox.subscribe, inbox.getSnapshot, disabledUberInbox.getSnapshot)
  return { ...snapshot, refresh: inbox.refresh }
}
