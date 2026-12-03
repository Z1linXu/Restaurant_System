import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { requireActiveDiningTable } from '../services/frontdeskConfigService'
import {
  cancelDraftOrder,
  buildOrderUpdatePayload,
  fetchOrderDetail,
  findEditableOrderByContext,
  mapFrozenOrderItem,
  submitOrderUpdate,
  updateEditableOrderHeader,
  type IdempotentOrderSubmitPayload,
} from '../services/orderService'
import type {
  BackendFixedComboSnapshot,
  BackendOrderItemOptionResponse,
  FixedComboComponent,
  BackendOrderItemResponse,
  BackendOrderResponse,
  ItemCustomizationDraft,
  LocalizedText,
  MenuItem,
  OrderLineItem,
  OrderSession,
} from '../types/ordering'
import { createIdempotencyKey } from '../utils/randomId'
import { ApiRequestError } from '../services/apiClient'
import { recordAppOperation } from '../services/networkStatus'
import {
  buildDraftContextKey,
  cleanupExpiredLocalDrafts,
  createLocalDraftRecord,
  localDraftKey,
  deleteLocalDraft,
  deleteLocalDraftIfClientMatches,
  readLocalDraft,
  reopenRejectedLocalDraft,
  resolveLocalDraftForOpen,
  saveLocalDraft,
  saveLocalDraftIfClientMatches,
  type LocalDraftContext,
  type LocalDraftRecord,
  type LocalDraftScope,
} from '../offline/localDrafts'
import {
  ORDER_OUTBOX_UPDATED_EVENT,
  createOrderOutboxRecord,
  isMenuCompatibilityFailure,
  readOrderOutboxRecord,
  recoverMenuCompatibilityOutboxRecord,
  saveOrderOutboxRecord,
  type OrderOutboxRecord,
} from '../offline/orderOutbox'
import {
  finalizeOfflineOrderRecords,
  terminalLocalStateForServerStatus,
} from '../offline/orderLifecycle'
import {
  kickOrderOutboxProcessor,
  processOrderOutboxRecord,
} from '../services/orderOutboxProcessor'
import { readMenuSnapshot } from '../offline/menuCache'
import { mapCatalog } from './useMenuCatalog'
import { resolveComboGroupOptionId } from '../utils/comboSelection'
import { buildOptionSnapshots, calculateDraftLineSubtotal, calculateSnapshotLineSubtotal, isAddOnOption } from '../utils/orderPricing'
import { activeTemplateGroups, templateSelectionError } from '../utils/templateCustomization'

function optionTag(option: BackendOrderItemOptionResponse, bogo = false): LocalizedText {
  const extraServing = bogo && isAddOnOption(option.option_type_snapshot, option.option_group_snapshot) && Number(option.price_delta) > 0
  const quantity = option.effective_total_quantity ?? (option.quantity ?? 1) * (extraServing ? 2 : 1)
  if (quantity > 1 || option.effective_total_quantity != null) {
    return {
      en: `${option.option_name_snapshot_en} x${quantity}`,
      zh: `${option.option_name_snapshot_zh} x${quantity}`,
      ...(option.option_name_snapshot_fr ? { fr: `${option.option_name_snapshot_fr} x${quantity}` } : {}),
    }
  }

  return {
    en: option.option_name_snapshot_en,
    zh: option.option_name_snapshot_zh,
    ...(option.option_name_snapshot_fr ? { fr: option.option_name_snapshot_fr } : {}),
  }
}

function buildItemSelection(item: BackendOrderItemResponse, menuItem: MenuItem | undefined): ItemCustomizationDraft {
  const draft: ItemCustomizationDraft = {
    itemId: String(item.id),
    ...(item.bogo ? { bogo: true } : {}),
    sizeId: undefined,
    soupBaseId: undefined,
    noodleTypeId: undefined,
    spicyLevelId: undefined,
    comboEnabled: false,
    comboEggId: undefined,
    comboSideId: undefined,
    comboSelections: {},
    comboSideRemoveIds: [],
    addOnQuantities: {},
    removeIds: [],
    quantity: item.quantity,
    notes: item.notes ?? '',
  }

  item.options.forEach((option) => {
    const optionId = String(option.option_id)
    const comboConfig = menuItem?.customization?.combo
    if (comboConfig?.optionId === optionId) {
      draft.comboEnabled = true
      return
    }
    if (comboConfig?.eggs.some((comboOption) => comboOption.id === optionId)) {
      draft.comboEnabled = true
      draft.comboEggId = optionId
      draft.comboSelections.COMBO_EGG = optionId
      return
    }
    if (comboConfig?.sides.some((comboOption) => comboOption.id === optionId)) {
      draft.comboEnabled = true
      draft.comboSideId = optionId
      draft.comboSelections.COMBO_SIDE = optionId
      return
    }
    const comboGroup = comboConfig?.groups.find((group) => group.options.some((comboOption) => comboOption.id === optionId))
    if (comboGroup) {
      draft.comboEnabled = true
      draft.comboSelections[comboGroup.groupCode] = optionId
      return
    }
    if (comboConfig?.sideRemoveOptions.some((comboOption) => comboOption.id === optionId)) {
      draft.comboSideRemoveIds.push(optionId)
      return
    }
    const templateGroup = menuItem?.optionGroups?.find((group) => group.kind !== 'COMBO' && group.options.some((candidate) => String(candidate.id) === optionId))
    if (templateGroup) {
      draft.groupSelections ??= {}
      draft.groupSelections[templateGroup.group_instance_code] ??= {}
      draft.groupSelections[templateGroup.group_instance_code][optionId] = option.quantity ?? 1
      return
    }
    switch (option.option_type_snapshot) {
      case 'size':
        draft.sizeId = optionId
        break
      case 'soup_base':
        draft.soupBaseId = optionId
        break
      case 'noodle_type':
        draft.noodleTypeId = optionId
        break
      case 'spicy_level':
        draft.spicyLevelId = optionId
        break
      case 'addon':
        draft.addOnQuantities[optionId] = option.quantity ?? 1
        break
      case 'remove':
        draft.removeIds.push(optionId)
        break
      default:
        break
    }
  })

  if (!draft.sizeId && menuItem?.customization?.sizes?.options[0]?.id) {
    draft.sizeId = menuItem.customization.sizes.options[0].id
  }
  if (!draft.soupBaseId && menuItem?.customization?.soupBases?.options[0]?.id) {
    draft.soupBaseId = menuItem.customization.soupBases.options[0].id
  }
  if (!draft.noodleTypeId && menuItem?.customization?.noodleTypes?.[0]?.id) {
    draft.noodleTypeId = menuItem.customization.noodleTypes[0].id
  }
  if (!draft.spicyLevelId && menuItem?.customization?.spicyLevels?.[0]?.id) {
    draft.spicyLevelId = menuItem.customization.spicyLevels[0].id
  }
  if (draft.comboEnabled && !draft.comboEggId && menuItem?.customization?.combo?.eggs[0]?.id) {
    draft.comboEggId = menuItem.customization.combo.groups.find((group) => group.groupCode === 'COMBO_EGG')?.defaultOptionId
      ?? menuItem.customization.combo.eggs[0].id
    draft.comboSelections.COMBO_EGG = draft.comboSelections.COMBO_EGG ?? draft.comboEggId
  }
  if (draft.comboEnabled && !draft.comboSideId && menuItem?.customization?.combo?.sides[0]?.id) {
    draft.comboSideId = menuItem.customization.combo.groups.find((group) => group.groupCode === 'COMBO_SIDE')?.defaultOptionId
      ?? menuItem.customization.combo.sides[0].id
    draft.comboSelections.COMBO_SIDE = draft.comboSelections.COMBO_SIDE ?? draft.comboSideId
  }
  if (draft.comboEnabled) {
    menuItem?.customization?.combo?.groups.forEach((group) => {
      if (!draft.comboSelections[group.groupCode] && group.required) {
        draft.comboSelections[group.groupCode] = group.defaultOptionId ?? group.options[0]?.id
      }
    })
  }

  return draft
}

function mapOrderItem(item: BackendOrderItemResponse, catalogItems: MenuItem[], locked = false): OrderLineItem {
  const menuItem = catalogItems.find((catalogItem) => catalogItem.id === String(item.menu_item_id))

  return {
    id: String(item.id),
    menuItemId: String(item.menu_item_id),
    nameEn: item.item_name_snapshot_en || menuItem?.nameEn || '',
    nameZh: item.item_name_snapshot_zh || menuItem?.nameZh || '',
    ...(item.item_name_snapshot_fr ? { nameFr: item.item_name_snapshot_fr } : {}),
    quantity: item.quantity,
    unitPrice: Number(item.unit_price),
    lineSubtotal: Number(item.line_amount),
    categoryCodeSnapshot: item.category_code_snapshot,
    stationIdSnapshot: item.station_id_snapshot == null ? null : String(item.station_id_snapshot),
    skuSnapshot: item.item_sku_snapshot ?? menuItem?.sku ?? null,
    itemTypeSnapshot: menuItem?.itemType ?? null,
    optionSnapshots: item.options.map((option) => ({
      optionId: String(option.option_id),
      optionType: option.option_type_snapshot ?? null,
      optionCode: option.option_code_snapshot,
      optionGroup: option.option_group_snapshot,
      parentOptionId: option.parent_option_id_snapshot == null ? null : String(option.parent_option_id_snapshot),
      nameEn: option.option_name_snapshot_en,
      nameZh: option.option_name_snapshot_zh,
      ...(option.option_name_snapshot_fr ? { nameFr: option.option_name_snapshot_fr } : {}),
      priceDelta: Number(option.price_delta),
      quantity: option.quantity,
      ...(option.effective_total_quantity != null ? { effectiveTotalQuantity: option.effective_total_quantity } : {}),
    })),
    selection: buildItemSelection(item, menuItem),
    summaryTags: item.options.map((option) => optionTag(option, item.bogo)),
    notes: item.notes ?? '',
    locked,
  }
}

export function mapServerOrderItems(order: Pick<BackendOrderResponse, 'items' | 'status'>, catalogItems: MenuItem[]): OrderLineItem[] {
  const result: OrderLineItem[] = []
  const groups = new Map<string, OrderLineItem>()
  for (const item of order.items) {
    const line = mapOrderItem(item, catalogItems, order.status !== 'draft')
    const combo = item.fixed_combo
    if (!combo) {
      result.push(line)
      continue
    }
    // Server component amounts contain their allocated share of the package.
    // The editor adds the package price to its configured extras only.
    const component = {
      groupCode: combo.group_code,
      line: { ...line, lineSubtotal: Number((line.lineSubtotal - line.unitPrice * line.quantity).toFixed(2)) },
    }
    const existing = groups.get(combo.group_id)
    if (existing?.fixedCombo) {
      existing.lineSubtotal = Number((existing.lineSubtotal + line.lineSubtotal).toFixed(2))
      existing.fixedCombo.components.push(component)
      continue
    }
    const parent = buildFixedComboLine(combo, [component], {
      id: `fixed-combo:${combo.group_id}`,
      lineSubtotal: line.lineSubtotal,
      locked: order.status !== 'draft',
    })
    groups.set(combo.group_id, parent)
    result.push(parent)
  }
  return result
}

function mapOrderToSession(order: BackendOrderResponse, slotLabel: string, tableLabel: string, catalogItems: MenuItem[]): OrderSession {
  return {
    orderId: String(order.id),
    slotLabel,
    tableLabel,
    status:
      order.status === 'draft'
        ? 'draft'
        : order.status === 'preparing'
          ? 'preparing'
          : 'submitted',
    isModifiedAfterSubmit: Boolean(order.is_modified_after_submit),
    orderNotes: order.order_notes == null ? undefined : order.order_notes,
    items: mapServerOrderItems(order, catalogItems),
  }
}

export function buildLocalLineItem(menuItem: MenuItem, draft: ItemCustomizationDraft, comboComponent = false): OrderLineItem {
  const selectionError = templateSelectionError(menuItem, draft)
  if (selectionError) throw new Error(selectionError)
  const summaryTags: LocalizedText[] = []
  for (const group of activeTemplateGroups(menuItem)) for (const option of group.options) {
    const quantity = draft.groupSelections?.[group.group_instance_code]?.[String(option.id)] ?? 0
    if (quantity <= 0) continue
    const billed = draft.bogo && isAddOnOption(option.option_type, option.option_group) && Number(option.price_delta) > 0 ? quantity * 2 : quantity
    const suffix = billed > 1 ? ` x${billed}` : ''
    summaryTags.push({ en: option.name_en + suffix, zh: option.name_zh + suffix, ...(option.name_fr ? { fr: option.name_fr + suffix } : {}) })
  }

  const pushOptionTag = (optionId: string | undefined) => {
    if (!optionId) {
      return
    }
    const allOptions = [
      ...(menuItem.customization?.sizes?.options ?? []),
      ...(menuItem.customization?.soupBases?.options ?? []),
      ...(menuItem.customization?.noodleTypes ?? []),
      ...(menuItem.customization?.spicyLevels ?? []),
      ...(menuItem.customization?.combo?.groups.flatMap((group) => group.options) ?? []),
      ...(menuItem.customization?.combo?.eggs ?? []),
      ...(menuItem.customization?.combo?.sides ?? []),
      ...(menuItem.customization?.combo?.sideRemoveOptions ?? []),
      ...(menuItem.customization?.addOns ?? []),
      ...(menuItem.customization?.removeOptions ?? []),
    ]
    const matched = allOptions.find((option) => option.id === optionId)
    if (matched) {
      summaryTags.push({ en: matched.labelEn, zh: matched.labelZh })
    }
  }

  pushOptionTag(draft.sizeId)
  pushOptionTag(draft.soupBaseId)
  pushOptionTag(draft.noodleTypeId)
  pushOptionTag(draft.spicyLevelId)
  if (draft.comboEnabled) {
    summaryTags.push({ en: 'Combo', zh: '套餐' })
    const comboGroups = menuItem.customization?.combo?.groups ?? []
    if (comboGroups.length) {
      comboGroups.forEach((group) => {
        pushOptionTag(resolveComboGroupOptionId(draft, group))
      })
    } else {
      pushOptionTag(draft.comboEggId ?? menuItem.customization?.combo?.eggs[0]?.id)
      pushOptionTag(draft.comboSideId ?? menuItem.customization?.combo?.sides[0]?.id)
    }
    draft.comboSideRemoveIds.forEach((optionId) => pushOptionTag(optionId))
  }
  Object.entries(draft.addOnQuantities).forEach(([optionId, quantity]) => {
    if (quantity <= 0) {
      return
    }
    const option = menuItem.customization?.addOns?.find((current) => current.id === optionId)
    if (!option) {
      return
    }
    const billed = draft.bogo && (option.priceDelta ?? 0) > 0 ? quantity * 2 : quantity
    const suffix = billed > 1 ? ` x${billed}` : ''
    summaryTags.push({ en: option.labelEn + suffix, zh: option.labelZh + suffix, ...(option.labelFr ? { fr: option.labelFr + suffix } : {}) })
  })
  draft.removeIds.forEach((optionId) => pushOptionTag(optionId))

  return {
    id: `temp-${menuItem.id}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
    menuItemId: menuItem.id,
    nameEn: menuItem.nameEn,
    nameZh: menuItem.nameZh,
    ...(menuItem.nameFr ? { nameFr: menuItem.nameFr } : {}),
    quantity: draft.quantity,
    unitPrice: menuItem.price,
    lineSubtotal: calculateDraftLineSubtotal(menuItem, draft, comboComponent),
    categoryCodeSnapshot: menuItem.categoryCode ?? null,
    stationIdSnapshot: menuItem.stationId ?? null,
    skuSnapshot: menuItem.sku ?? null,
    itemTypeSnapshot: menuItem.itemType ?? null,
    optionSnapshots: buildOptionSnapshots(menuItem, draft),
    selection: draft,
    summaryTags,
    notes: draft.notes,
    locked: false,
  }
}

export function buildFixedComboLine(
  combo: Pick<BackendFixedComboSnapshot, 'id' | 'name' | 'name_zh' | 'name_fr' | 'price' | 'revision'>,
  components: FixedComboComponent[],
  confirmed?: { id: string; lineSubtotal: number; locked: boolean },
): OrderLineItem {
  return {
    id: confirmed?.id ?? createIdempotencyKey('temp-fixed-combo'),
    menuItemId: `fixed-combo:${combo.id}`,
    nameEn: combo.name,
    nameZh: combo.name_zh ?? combo.name,
    nameFr: combo.name_fr,
    quantity: 1,
    unitPrice: Number(combo.price),
    lineSubtotal: confirmed?.lineSubtotal ?? (Math.round(Number(combo.price) * 100) + components.reduce(
      (sum, item) => sum + Math.round(item.line.lineSubtotal * 100), 0,
    )) / 100,
    optionSnapshots: [],
    selection: {
      comboEnabled: false,
      comboSelections: {},
      comboSideRemoveIds: [],
      addOnQuantities: {},
      removeIds: [],
      quantity: 1,
      notes: '',
    },
    summaryTags: [],
    notes: '',
    locked: confirmed?.locked ?? false,
    fixedCombo: { id: combo.id, revision: combo.revision, components },
  }
}

interface DraftOfflineIdentity {
  orderNotesEnabled?: boolean
  accountId: number | null
  organizationId: number | null
  menuRevision: number
}

export function buildFrozenSubmitPayload(
  record: LocalDraftRecord,
  items: OrderLineItem[],
  catalogItems: MenuItem[],
): IdempotentOrderSubmitPayload {
  return {
    client_order_id: record.clientOrderId,
    idempotency_key: record.clientOrderId,
    local_draft_id: record.localDraftId,
    organization_id: record.organizationId,
    store_id: record.storeId,
    server_order_id: record.serverOrderId,
    order_type: record.context.orderType,
    table_no: record.context.orderType === 'dine_in' ? record.context.tableNo : null,
    pickup_no: record.context.orderType === 'pickup' ? record.context.pickupNo : null,
    menu_revision: record.menuRevision,
    ...(record.orderNotes !== undefined ? { order_notes: record.orderNotes.trim() } : {}),
    expected_subtotal_amount: Number(
      items.reduce((total, item) => total + item.lineSubtotal, 0).toFixed(2),
    ),
    items: items.map((item) => mapFrozenOrderItem(item, catalogItems)),
  }
}

async function buildRecoverySubmitPayload(
  record: LocalDraftRecord,
  items: OrderLineItem[],
  catalogItems: MenuItem[],
  localScope: LocalDraftScope,
) {
  try {
    return buildFrozenSubmitPayload(record, items, catalogItems)
  } catch (currentCatalogError) {
    const historicalSnapshot = await readMenuSnapshot(localScope, record.menuRevision).catch(() => null)
    if (!historicalSnapshot) throw currentCatalogError
    return buildFrozenSubmitPayload(record, items, mapCatalog(historicalSnapshot.catalog).items)
  }
}

function resizeSnapshotLineSubtotal(item: OrderLineItem, nextQuantity: number) {
  if (item.optionSnapshots) {
    return calculateSnapshotLineSubtotal(item.unitPrice, nextQuantity, item.optionSnapshots, item.selection.bogo)
  }
  const currentQuantity = Math.max(1, item.quantity)
  return Number(((item.lineSubtotal / currentQuantity) * nextQuantity).toFixed(2))
}

function readOrderNotes(order: BackendOrderResponse | null, fallback?: string) {
  return order && order.order_notes !== undefined ? (order.order_notes ?? '') : fallback
}

const LOCAL_DRAFT_SAVE_DEBOUNCE_MS = 200
const UPDATE_REVIEW_MESSAGE = '服务器订单已更新，但本机仍有未确认的加单记录。请先核对订单；本机记录已保留，不能直接再次 Update。'
type UpdateLocalDraftRecord = LocalDraftRecord & { updateRequiresReview?: boolean }

function serverItemsAdvanced(previous: BackendOrderResponse | null, current: BackendOrderResponse) {
  if (!previous) return true
  return previous.current_revision !== current.current_revision
    || previous.items.map((item) => item.id).join(',') !== current.items.map((item) => item.id).join(',')
}

export function useDraftOrder(
  storeId: number,
  slotLabel: string,
  tableLabel: string,
  orderType: 'dine_in' | 'pickup',
  pickupLabel: string | null,
  catalogItems: MenuItem[],
  offlineIdentity: DraftOfflineIdentity,
) {
  const [order, setOrder] = useState<BackendOrderResponse | null>(null)
  const [orderNotes, setOrderNotes] = useState<string | undefined>(undefined)
  const [stagedItems, setStagedItems] = useState<OrderLineItem[] | null>(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [persistenceError, setPersistenceError] = useState<string | null>(null)
  const [localDraftId, setLocalDraftId] = useState<string | null>(null)
  const [clientOrderId, setClientOrderId] = useState<string | null>(null)
  const [lastLocalSavedAt, setLastLocalSavedAt] = useState<string | null>(null)
  const [outboxRecord, setOutboxRecord] = useState<OrderOutboxRecord | null>(null)
  const submitInFlightRef = useRef(false)
  const updateIdempotencyKeyRef = useRef<string | null>(null)
  const localDraftRef = useRef<UpdateLocalDraftRecord | null>(null)
  const [updateRequiresReview, setUpdateRequiresReview] = useState(false)
  const [pendingUpdateConfirmation, setPendingUpdateConfirmation] = useState(false)
  const updateConfirmationRef = useRef<{ identity: string; promise: Promise<BackendOrderResponse> } | null>(null)
  const lastConfirmedUpdateBatchIdRef = useRef<number | null>(null)
  const draftSaveQueueRef = useRef<Promise<void>>(Promise.resolve())
  const queueDraftSave = useCallback((draft: UpdateLocalDraftRecord) => {
    const write = draftSaveQueueRef.current.then(() => saveLocalDraftIfClientMatches(draft, draft.clientOrderId))
    draftSaveQueueRef.current = write.then(() => undefined, () => undefined)
    return write
  }, [])
  const saveTimerRef = useRef<number | null>(null)
  const flushLocalDraftRef = useRef<() => Promise<void>>(async () => undefined)

  const localScope = useMemo<LocalDraftScope | null>(() => {
    if (offlineIdentity.accountId == null || offlineIdentity.organizationId == null) return null
    return {
      accountId: offlineIdentity.accountId,
      organizationId: offlineIdentity.organizationId,
      storeId,
    }
  }, [offlineIdentity.accountId, offlineIdentity.organizationId, storeId])
  const localContext = useMemo<LocalDraftContext>(() => ({
    orderType,
    slotLabel,
    tableLabel,
    tableNo: orderType === 'dine_in' ? slotLabel : null,
    pickupNo: orderType === 'pickup' ? (pickupLabel ?? slotLabel) : null,
  }), [orderType, pickupLabel, slotLabel, tableLabel])
  const contextKey = useMemo(() => buildDraftContextKey(localContext), [localContext])
  const currentDraftKeyRef = useRef<string | null>(null)
  currentDraftKeyRef.current = localScope ? localDraftKey(localScope, contextKey) : null

  const mapServerItems = useCallback((nextOrder: BackendOrderResponse) => mapServerOrderItems(nextOrder, catalogItems), [catalogItems])

  const confirmPendingUpdate = useCallback(async (draft: UpdateLocalDraftRecord) => {
    const payload = draft.updatePayload
    if (!payload || !draft.serverOrderId) throw new Error('本机更新请求不可用；内容已保留。')
    const identity = JSON.stringify([draft.key, draft.clientOrderId, payload.idempotency_key])
    if (updateConfirmationRef.current?.identity === identity) return updateConfirmationRef.current.promise
    const isCurrent = () => currentDraftKeyRef.current === draft.key && localDraftRef.current?.clientOrderId === draft.clientOrderId
    const confirmation = (async () => {
      let refreshed: BackendOrderResponse
      let batchId: number
      try {
        const result = await submitOrderUpdate(draft.serverOrderId!, payload.idempotency_key,
          draft.items.filter((item) => item.id.startsWith('temp-')), catalogItems,
          payload.order_notes === undefined ? undefined : { orderNotes: payload.order_notes, expectedRevision: payload.expected_revision! }, payload, draft.storeId)
        refreshed = result.order
        batchId = result.update_batch_id
      } catch (updateError) {
        // A confirmed rejection permits editing again. A transport/5xx/auth failure
        // cannot prove whether the original transaction committed: keep its exact intent.
        if (updateError instanceof ApiRequestError && (updateError.status === 400 || updateError.status === 422 || updateError.code === 'ORDER_REVISION_STALE' || updateError.code === 'FIXED_COMBO_CHANGED')) {
          const stale = updateError.code === 'ORDER_REVISION_STALE'
          const rejected = { ...draft, updatePayload: undefined, updateIdempotencyKey: undefined, updateRequiresReview: stale }
          if (isCurrent()) localDraftRef.current = rejected
          await queueDraftSave(rejected)
          if (isCurrent()) {
            updateIdempotencyKeyRef.current = null
            setPendingUpdateConfirmation(false); setUpdateRequiresReview(stale)
          }
        }
        throw updateError
      }
      if (isCurrent() && saveTimerRef.current != null) { window.clearTimeout(saveTimerRef.current); saveTimerRef.current = null }
      const confirmedItems = mapServerItems(refreshed)
      const confirmedNotes = offlineIdentity.orderNotesEnabled ? readOrderNotes(refreshed, draft.orderNotes) : undefined
      if (isCurrent()) { setOrder(refreshed); setOrderNotes(confirmedNotes); setStagedItems(confirmedItems) }
      const confirmedDraft = { ...draft, mode: 'SERVER_ORDER_UPDATE' as const, serverOrderId: refreshed.id,
        serverOrderSnapshot: refreshed, items: confirmedItems, orderNotes: confirmedNotes,
        updatePayload: undefined, updateIdempotencyKey: undefined, updateRequiresReview: false, lastError: null }
      if (isCurrent()) localDraftRef.current = confirmedDraft
      try {
        const saved = await queueDraftSave(confirmedDraft)
        if (!saved) throw new Error('本机草稿身份已改变')
        if (localDraftRef.current === confirmedDraft) localDraftRef.current = saved
        if (isCurrent()) { setLastLocalSavedAt(saved.updatedAt); setPersistenceError(null) }
      } catch {
        const message = '服务器已确认更新，但本机确认记录保存失败。请核对订单后再继续；不要重复 Update。'
        if (isCurrent()) { setUpdateRequiresReview(true); setPersistenceError(message) }
        throw new Error(message)
      }
      if (isCurrent()) {
        lastConfirmedUpdateBatchIdRef.current = batchId
        updateIdempotencyKeyRef.current = null
        setPendingUpdateConfirmation(false); setUpdateRequiresReview(false)
      }
      return refreshed
    })()
    updateConfirmationRef.current = { identity, promise: confirmation }
    try { return await confirmation } finally {
      if (updateConfirmationRef.current?.promise === confirmation) updateConfirmationRef.current = null
    }
  }, [catalogItems, mapServerItems, offlineIdentity.orderNotesEnabled, queueDraftSave])

  useEffect(() => {
    let active = true
    setOrder(null)
    setStagedItems(null)
    setLoading(true)
    setError(null)
    setPersistenceError(null)
    setOutboxRecord(null)
    setUpdateRequiresReview(false)
    setPendingUpdateConfirmation(false)
    lastConfirmedUpdateBatchIdRef.current = null
    localDraftRef.current = null

    const load = async () => {
      let cached: UpdateLocalDraftRecord | null = null
      if (localScope) {
        try {
          void cleanupExpiredLocalDrafts().catch(() => undefined)
          let storedDraft = await readLocalDraft(localScope, contextKey)
          let pendingSubmission = storedDraft
            ? await readOrderOutboxRecord(
                storedDraft.accountId,
                storedDraft.organizationId,
                storedDraft.storeId,
                storedDraft.clientOrderId,
              )
            : null
          if (storedDraft && pendingSubmission && isMenuCompatibilityFailure(pendingSubmission.lastErrorCode)) {
            const recoveredPayload = await buildRecoverySubmitPayload(
              storedDraft,
              storedDraft.items,
              catalogItems,
              localScope,
            )
            pendingSubmission = await saveOrderOutboxRecord(
              recoverMenuCompatibilityOutboxRecord(pendingSubmission, recoveredPayload),
            )
            storedDraft = await saveLocalDraft({
              ...storedDraft,
              submitState: 'QUEUED',
              payloadHash: pendingSubmission.payloadHash,
              lastError: null,
              nextRetryAt: pendingSubmission.nextRetryAt,
            })
            kickOrderOutboxProcessor()
          }
          const resolvedDraft = resolveLocalDraftForOpen(
            localScope,
            localContext,
            offlineIdentity.menuRevision,
            storedDraft,
            pendingSubmission?.state ?? null,
          )
          if (resolvedDraft !== storedDraft) {
            cached = await saveLocalDraft(resolvedDraft)
            pendingSubmission = null
          } else {
            cached = storedDraft
          }
          if (!active) return
          if (!cached) throw new Error('本机草稿初始化失败')
          localDraftRef.current = cached
          updateIdempotencyKeyRef.current = cached.updateIdempotencyKey ?? null
          setLocalDraftId(cached.localDraftId)
          setClientOrderId(cached.clientOrderId)
          setLastLocalSavedAt(cached.updatedAt)
          setOrder(cached.serverOrderSnapshot)
          setOrderNotes(offlineIdentity.orderNotesEnabled ? cached.orderNotes ?? readOrderNotes(cached.serverOrderSnapshot) : undefined)
          setUpdateRequiresReview(Boolean(cached.updateRequiresReview))
          setPendingUpdateConfirmation(Boolean(cached.updatePayload))
          setStagedItems(cached.items)
          setLoading(false)
          if (active) setOutboxRecord(pendingSubmission)
        } catch (storageError) {
          if (active) {
            setPersistenceError(storageError instanceof Error ? storageError.message : '本机草稿存储不可用')
          }
        }
      }

      try {
        if (cached?.updatePayload) {
          const confirmed = await confirmPendingUpdate(cached)
          if (!active) return
          cached = { ...cached, serverOrderSnapshot: confirmed, items: mapServerItems(confirmed),
            orderNotes: offlineIdentity.orderNotesEnabled ? readOrderNotes(confirmed, cached.orderNotes) : undefined,
            updatePayload: undefined, updateIdempotencyKey: undefined, updateRequiresReview: false }
        }
        let resolvedOrder = await findEditableOrderByContext({
          storeId,
          orderType,
          tableNo: orderType === 'dine_in' ? slotLabel : null,
          pickupNo: orderType === 'pickup' ? (pickupLabel ?? slotLabel) : null,
        })
        if (!active) return
        if (!resolvedOrder && cached?.serverOrderId && localScope) {
          const linkedOrder = await fetchOrderDetail(cached.serverOrderId)
          const terminalState = terminalLocalStateForServerStatus(linkedOrder.status)
          if (terminalState) {
            await finalizeOfflineOrderRecords(localScope, linkedOrder.id, linkedOrder.status)
            const freshDraft = createLocalDraftRecord(
              localScope,
              localContext,
              offlineIdentity.menuRevision,
            )
            cached = await saveLocalDraft(freshDraft)
            if (!active) return
            localDraftRef.current = cached
            setLocalDraftId(cached.localDraftId)
            setClientOrderId(cached.clientOrderId)
            setLastLocalSavedAt(cached.updatedAt)
            setOutboxRecord(null)
            setOrder(null)
            setOrderNotes(offlineIdentity.orderNotesEnabled ? '' : undefined)
            setStagedItems([])
            return
          }
          resolvedOrder = linkedOrder
        }
        if (!resolvedOrder) {
          setOrder(null)
          setOrderNotes(offlineIdentity.orderNotesEnabled && cached?.mode === 'LOCAL_NEW_ORDER' ? cached.orderNotes : undefined)
          setStagedItems(cached?.mode === 'LOCAL_NEW_ORDER' ? cached.items : [])
          return
        }
        const serverUpdatedAt = new Date(resolvedOrder.updated_at).getTime()
        const localUpdatedAt = cached ? new Date(cached.updatedAt).getTime() : 0
        const keepLocalItems = Boolean(
          cached
          && cached.serverOrderId === resolvedOrder.id
          && cached.items.length > 0
          && (cached.mode === 'SERVER_ORDER_UPDATE' || localUpdatedAt > serverUpdatedAt),
        )
        const localNotesChanged = cached?.orderNotes !== undefined && cached.orderNotes.trim() !== (cached.serverOrderSnapshot?.order_notes ?? '').trim()
        const keepLocalNotes = Boolean(cached && localNotesChanged && cached.serverOrderId === resolvedOrder.id
          && (cached.mode === 'SERVER_ORDER_UPDATE' || localUpdatedAt > serverUpdatedAt))
        const needsUpdateReview = Boolean(cached?.updateRequiresReview || (
          (keepLocalItems || keepLocalNotes) && cached?.mode === 'SERVER_ORDER_UPDATE'
          && (cached.items.some((item) => item.id.startsWith('temp-')) || localNotesChanged)
          && serverItemsAdvanced(cached.serverOrderSnapshot, resolvedOrder)
        ))
        setUpdateRequiresReview(needsUpdateReview)
        if (needsUpdateReview) setError(UPDATE_REVIEW_MESSAGE)
        const nextItems = keepLocalItems ? cached!.items : mapServerItems(resolvedOrder)
        const nextNotes = !offlineIdentity.orderNotesEnabled ? undefined : keepLocalNotes ? cached!.orderNotes : readOrderNotes(resolvedOrder)
        setOrder(resolvedOrder)
        setOrderNotes(nextNotes)
        setStagedItems(nextItems)
        if (resolvedOrder.status !== 'draft') setOutboxRecord(null)

        if (cached) {
          localDraftRef.current = {
            ...cached,
            context: localContext,
            mode: resolvedOrder.status === 'draft' ? 'LOCAL_NEW_ORDER' : 'SERVER_ORDER_UPDATE',
            serverOrderId: resolvedOrder.id,
            serverOrderSnapshot: resolvedOrder,
            items: nextItems,
            orderNotes: nextNotes,
            updateRequiresReview: needsUpdateReview,
            menuRevision: offlineIdentity.menuRevision,
            lastError: null,
          }
          const draftToSave = localDraftRef.current
          void queueDraftSave(draftToSave)
            .then((saved) => {
              if (!saved || localDraftRef.current !== draftToSave) return
              localDraftRef.current = saved
              if (active) setLastLocalSavedAt(saved.updatedAt)
            })
            .catch((storageError) => {
              if (active) setPersistenceError(storageError instanceof Error ? storageError.message : '本机草稿保存失败')
            })
        }
      } catch (loadError) {
        if (!active) return
        if (cached) {
          setOrder(cached.serverOrderSnapshot)
          setOrderNotes(offlineIdentity.orderNotesEnabled ? cached.orderNotes ?? readOrderNotes(cached.serverOrderSnapshot) : undefined)
          setStagedItems(cached.items)
          setError(cached.mode === 'SERVER_ORDER_UPDATE'
            ? '网络暂不可用，暂时显示最近确认的服务器订单；不会将其降级为本机新订单。'
            : '网络暂不可用，已恢复本机草稿；尚未同步的内容只保存在本机。')
        } else {
          setError(loadError instanceof Error ? loadError.message : 'Failed to open draft order')
        }
      } finally {
        if (active) setLoading(false)
      }
    }

    void load()
    return () => {
      active = false
    }
  }, [confirmPendingUpdate, contextKey, localContext, localScope, mapServerItems, offlineIdentity.menuRevision, offlineIdentity.orderNotesEnabled, orderType, pickupLabel, queueDraftSave, slotLabel, storeId])

  const runMutation = useCallback(async (operation: () => Promise<BackendOrderResponse>) => {
    setSaving(true)
    setError(null)
    try {
      if (localDraftRef.current?.updatePayload) return await confirmPendingUpdate(localDraftRef.current)
      const nextOrder = await operation()
      const cached = localDraftRef.current
      const pendingNotes = cached?.orderNotes
      const notesChanged = pendingNotes !== undefined && pendingNotes.trim() !== (cached?.serverOrderSnapshot?.order_notes ?? '').trim()
      const pendingItems = cached?.items.some((item) => item.id.startsWith('temp-'))
      const needsReview = Boolean(cached?.updateRequiresReview || (cached?.mode === 'SERVER_ORDER_UPDATE'
        && (notesChanged || pendingItems) && serverItemsAdvanced(cached.serverOrderSnapshot, nextOrder)))
      const nextNotes = offlineIdentity.orderNotesEnabled ? notesChanged ? pendingNotes : readOrderNotes(nextOrder) : undefined
      const nextItems = pendingItems ? cached!.items : mapServerItems(nextOrder)
      setOrder(nextOrder)
      setOrderNotes(nextNotes)
      setStagedItems(nextItems)
      setUpdateRequiresReview(needsReview)
      if (needsReview) setError(UPDATE_REVIEW_MESSAGE)
      if (cached) {
        const nextDraft = { ...cached, serverOrderSnapshot: nextOrder, orderNotes: nextNotes, items: nextItems, updateRequiresReview: needsReview }
        localDraftRef.current = nextDraft
        const saved = await queueDraftSave(nextDraft)
        if (saved && localDraftRef.current === nextDraft) localDraftRef.current = saved
      }
      return nextOrder
    } catch (mutationError) {
      const message = mutationError instanceof Error ? mutationError.message : 'Draft order update failed'
      setError(message)
      throw mutationError
    } finally {
      setSaving(false)
    }
  }, [confirmPendingUpdate, mapServerItems, offlineIdentity.orderNotesEnabled, queueDraftSave])

  const session = useMemo(() => {
    const baseSession = order
      ? mapOrderToSession(order, slotLabel, tableLabel, catalogItems)
      : localDraftId
        ? {
            orderId: localDraftId,
            slotLabel,
            tableLabel,
            status: 'draft' as const,
            isModifiedAfterSubmit: false,
            items: [] as OrderLineItem[],
          }
        : null
    if (!baseSession) return null
    const effectiveItems = stagedItems ?? baseSession.items
    const dirty = effectiveItems.some((item) => item.id.startsWith('temp-'))
      || pendingUpdateConfirmation
      || Boolean(order && order.status !== 'draft' && orderNotes !== undefined && orderNotes.trim() !== (order.order_notes ?? '').trim())
    return {
      ...baseSession,
      isModifiedAfterSubmit: dirty,
      items: effectiveItems,
      orderNotes,
    }
  }, [catalogItems, localDraftId, order, orderNotes, pendingUpdateConfirmation, slotLabel, stagedItems, tableLabel])

  useEffect(() => {
    if (!session || !localDraftRef.current) return
    localDraftRef.current = {
      ...localDraftRef.current,
      context: localContext,
      mode: !order || order.status === 'draft' ? 'LOCAL_NEW_ORDER' : 'SERVER_ORDER_UPDATE',
      serverOrderId: order?.id ?? null,
      serverOrderSnapshot: order,
      items: session.items,
      orderNotes: session.orderNotes,
      menuRevision: localDraftRef.current.items.length === 0
        && localDraftRef.current.submitState === 'LOCAL_DRAFT'
        ? offlineIdentity.menuRevision
        : localDraftRef.current.menuRevision,
    }
    if (saveTimerRef.current != null) window.clearTimeout(saveTimerRef.current)
    saveTimerRef.current = window.setTimeout(() => {
      void flushLocalDraftRef.current()
    }, LOCAL_DRAFT_SAVE_DEBOUNCE_MS)
    return () => {
      if (saveTimerRef.current != null) window.clearTimeout(saveTimerRef.current)
    }
  }, [offlineIdentity.menuRevision, localContext, order, session])

  const flushLocalDraft = useCallback(async () => {
    if (saveTimerRef.current != null) {
      window.clearTimeout(saveTimerRef.current)
      saveTimerRef.current = null
    }
    if (!localDraftRef.current) return
    const draftToSave = localDraftRef.current
    try {
      const saved = await queueDraftSave(draftToSave)
      if (!saved || localDraftRef.current !== draftToSave) return
      localDraftRef.current = saved
      setLastLocalSavedAt(saved.updatedAt)
      setPersistenceError(null)
    } catch (storageError) {
      const message = storageError instanceof Error ? storageError.message : '本机草稿保存失败'
      setPersistenceError(message)
      throw storageError
    }
  }, [queueDraftSave])
  flushLocalDraftRef.current = flushLocalDraft

  useEffect(() => {
    const flush = () => {
      void flushLocalDraftRef.current().catch(() => undefined)
    }
    const handleVisibility = () => {
      if (document.visibilityState === 'hidden') flush()
    }
    window.addEventListener('pagehide', flush)
    document.addEventListener('visibilitychange', handleVisibility)
    return () => {
      window.removeEventListener('pagehide', flush)
      document.removeEventListener('visibilitychange', handleVisibility)
    }
  }, [])

  useEffect(() => {
    const handleOutboxUpdate = (event: Event) => {
      const record = (event as CustomEvent<OrderOutboxRecord>).detail
      if (!record || record.clientOrderId !== localDraftRef.current?.clientOrderId) return
      setOutboxRecord(record)
      const currentDraft = localDraftRef.current
      if (currentDraft) {
        const updatedDraft = {
          ...currentDraft,
          submitState: record.state,
          lastError: record.lastErrorMessage,
          nextRetryAt: record.nextRetryAt,
          serverOrderId: record.serverOrderId ?? currentDraft.serverOrderId,
        }
        if (record.state === 'SUBMITTED' && localScope) {
          if (saveTimerRef.current != null) {
            window.clearTimeout(saveTimerRef.current)
            saveTimerRef.current = null
          }
          localDraftRef.current = null
          void deleteLocalDraftIfClientMatches(
            localScope,
            contextKey,
            currentDraft.clientOrderId,
          ).catch(() => undefined)
        } else {
          localDraftRef.current = updatedDraft
          void queueDraftSave(updatedDraft)
            .then((saved) => {
              if (!saved || localDraftRef.current !== updatedDraft) return
              localDraftRef.current = saved
              setLastLocalSavedAt(saved.updatedAt)
            })
            .catch(() => undefined)
        }
      }
      if (record.state === 'SUBMITTED' && record.serverOrderId) {
        void fetchOrderDetail(record.serverOrderId)
          .then((submittedOrder) => {
            setOrder(submittedOrder)
            setOrderNotes((current) => offlineIdentity.orderNotesEnabled ? readOrderNotes(submittedOrder, current) : undefined)
            setStagedItems(mapServerItems(submittedOrder))
          })
          .catch(() => undefined)
      }
    }
    window.addEventListener(ORDER_OUTBOX_UPDATED_EVENT, handleOutboxUpdate)
    return () => window.removeEventListener(ORDER_OUTBOX_UPDATED_EVENT, handleOutboxUpdate)
  }, [contextKey, localScope, mapServerItems, offlineIdentity.orderNotesEnabled, queueDraftSave])

  const isDraftOrder = !order || order.status === 'draft'
  const syncStagedItems = (updater: (items: OrderLineItem[]) => OrderLineItem[]) => {
    setStagedItems((current) => updater(current ?? []))
    return Promise.resolve(order)
  }

  const draftSubmissionLocked = updateRequiresReview || Boolean(isDraftOrder && outboxRecord && ![
    'LOCAL_DRAFT',
    'CANCELLED_LOCAL',
  ].includes(outboxRecord.state))

  const requireLocalDraftEditable = () => {
    if (localDraftRef.current?.updatePayload) {
      const message = '请先重试更新订单以确认上次更新；本机内容已保留。'
      setError(message)
      throw new Error(message)
    }
    if (!draftSubmissionLocked) return
    const message = updateRequiresReview ? UPDATE_REVIEW_MESSAGE : '订单已进入待提交队列。如需修改，请先选择“返回修改”。'
    setError(message)
    throw new Error(message)
  }

  const removeLocalRecord = async () => {
    if (!localScope) return
    if (saveTimerRef.current != null) window.clearTimeout(saveTimerRef.current)
    await deleteLocalDraft(localScope, contextKey)
    localDraftRef.current = null
  }

  return {
    order,
    session,
    loading,
    saving,
    error,
    persistenceError,
    localDraftId,
    clientOrderId,
    lastLocalSavedAt,
    localDraftMode: localDraftRef.current?.mode ?? 'LOCAL_NEW_ORDER',
    localSubmitState: outboxRecord?.state
      ?? (localDraftRef.current?.mode === 'SERVER_ORDER_UPDATE'
        ? 'SUBMITTED'
        : localDraftRef.current?.submitState)
      ?? 'LOCAL_DRAFT',
    outboxRecord,
    draftSubmissionLocked,
    draftEditingLocked: draftSubmissionLocked || pendingUpdateConfirmation,
    pendingUpdateConfirmation,
    getConfirmedUpdateBatchId: () => lastConfirmedUpdateBatchIdRef.current,
    saveLocalDraftNow: flushLocalDraft,
    addItem: async (menuItem: MenuItem, draft: ItemCustomizationDraft) => {
      requireLocalDraftEditable()
      if (isDraftOrder) return syncStagedItems((items) => [...items, buildLocalLineItem(menuItem, draft)])
      return syncStagedItems((items) => [...items, buildLocalLineItem(menuItem, draft)])
    },
    saveFixedComboLine: async (line: OrderLineItem, editingItemId?: string) => {
      requireLocalDraftEditable()
      return syncStagedItems((items) => editingItemId == null
        ? [...items, line]
        : items.map((item) => item.id === editingItemId && !item.locked ? { ...line, id: item.id } : item))
    },
    updateItem: async (itemId: string | number, draft: ItemCustomizationDraft) => {
      requireLocalDraftEditable()
      return syncStagedItems((items) => items.map((item) => {
        if (item.id !== String(itemId) || item.locked) return item
        const menuItem = catalogItems.find((candidate) => candidate.id === item.menuItemId)
        if (!menuItem) return item
        return { ...buildLocalLineItem(menuItem, draft), id: item.id }
      }))
    },
    updateOrderNotes: (notes: string) => {
      if (!offlineIdentity.orderNotesEnabled) return
      requireLocalDraftEditable()
      if (localDraftRef.current) localDraftRef.current = { ...localDraftRef.current, orderNotes: notes }
      setOrderNotes(notes)
    },
    updateItemNote: async (itemId: string | number, notes: string) => {
      requireLocalDraftEditable()
      const itemKey = String(itemId)
      return syncStagedItems((items) => items.map((item) => (
        item.id === itemKey && !item.locked ? { ...item, notes, selection: { ...item.selection, notes } } : item
      )))
    },
    incrementItem: async (itemId: string | number, currentQuantity: number) => {
      requireLocalDraftEditable()
      return syncStagedItems((items) => items.map((item) => {
        if (item.id !== String(itemId) || item.locked || item.fixedCombo) return item
        const nextSelection = { ...item.selection, quantity: currentQuantity + 1 }
        return {
          ...item,
          quantity: currentQuantity + 1,
          selection: nextSelection,
          lineSubtotal: resizeSnapshotLineSubtotal(item, currentQuantity + 1),
        }
      }))
    },
    decrementItem: async (itemId: string | number, currentQuantity: number) => {
      requireLocalDraftEditable()
      return syncStagedItems((items) => {
        const target = items.find((item) => item.id === String(itemId))
        if (target?.locked) return items
        if (currentQuantity <= 1) return items.filter((item) => item.id !== String(itemId))
        return items.map((item) => {
          if (item.id !== String(itemId)) return item
          const nextSelection = { ...item.selection, quantity: currentQuantity - 1 }
          return {
            ...item,
            quantity: currentQuantity - 1,
            selection: nextSelection,
            lineSubtotal: resizeSnapshotLineSubtotal(item, currentQuantity - 1),
          }
        })
      })
    },
    removeItem: async (itemId: string | number) => {
      requireLocalDraftEditable()
      return syncStagedItems((items) => items.filter((item) => item.id !== String(itemId) || item.locked))
    },
    cancelOrder: async () => {
      if (localDraftRef.current?.updatePayload) {
        throw new Error('请先重试更新订单以确认上次更新；本机内容已保留。')
      }
      if (outboxRecord?.state === 'SUBMITTING') {
        const message = '订单正在提交，暂时不能取消本机记录。请等待服务器确认。'
        setError(message)
        throw new Error(message)
      }
      if (outboxRecord) {
        await saveOrderOutboxRecord({
          ...outboxRecord,
          state: 'CANCELLED_LOCAL',
          nextRetryAt: null,
        })
      }
      if (order?.status === 'draft') {
        await cancelDraftOrder(order.id).catch(() => undefined)
      }
      await removeLocalRecord()
      setStagedItems([])
      setOutboxRecord(null)
      return order
    },
    submitOrder: async () => {
      if (updateRequiresReview) { setError(UPDATE_REVIEW_MESSAGE); return null }
      if (submitInFlightRef.current) return null
      lastConfirmedUpdateBatchIdRef.current = null
      if (orderType === 'dine_in') {
        try { await requireActiveDiningTable(storeId, slotLabel) }
        catch (error) { setError(error instanceof Error ? error.message : '无法确认桌台状态；本机草稿已保留。'); return null }
      }
      if (!session?.items.length) {
        setError('订单至少需要一个菜品。')
        return null
      }
      if (localDraftRef.current) {
        localDraftRef.current = { ...localDraftRef.current, items: session.items, orderNotes: session.orderNotes }
      }
      await flushLocalDraft().catch(() => undefined)
      if (submitInFlightRef.current) return null
      const submitStartedAtMs = Date.now()
      const submitStartedAt = new Date(submitStartedAtMs).toISOString()
      const recordSubmit = (stage: 'STARTED' | 'SUCCEEDED' | 'FAILED', submitError?: unknown) => {
        recordAppOperation({
          operation: 'ORDER_SUBMIT',
          stage,
          storeId,
          startedAt: submitStartedAt,
          completedAt: stage === 'STARTED' ? null : new Date().toISOString(),
          latencyMs: stage === 'STARTED' ? null : Date.now() - submitStartedAtMs,
          errorCode: submitError instanceof ApiRequestError
            ? (submitError.code ?? `HTTP_${submitError.status}`)
            : submitError ? 'ORDER_SUBMIT_FAILED' : null,
        })
      }
      recordSubmit('STARTED')
      submitInFlightRef.current = true
      if (!isDraftOrder) {
        const newItems = (stagedItems ?? []).filter((item) => item.id.startsWith('temp-'))
        const notesChanged = orderNotes !== undefined && orderNotes.trim() !== (order.order_notes ?? '').trim()
        if (!newItems.length && !notesChanged && !localDraftRef.current?.updatePayload) {
          setError('No new items to update')
          recordSubmit('FAILED', new Error('No new items to update'))
          submitInFlightRef.current = false
          return order
        }
        setSaving(true)
        setError(null)
        try {
          const idempotencyKey = localDraftRef.current?.updatePayload?.idempotency_key ?? updateIdempotencyKeyRef.current ?? localDraftRef.current?.updateIdempotencyKey ?? createIdempotencyKey('order-update')
          updateIdempotencyKeyRef.current = idempotencyKey
          let updatingDraft = localDraftRef.current
          if (updatingDraft) {
            updatingDraft = { ...updatingDraft, updateIdempotencyKey: idempotencyKey,
              updatePayload: updatingDraft.updatePayload ?? buildOrderUpdatePayload(idempotencyKey, newItems, catalogItems,
                orderNotes === undefined ? undefined : { orderNotes, expectedRevision: order.current_revision }) }
            localDraftRef.current = updatingDraft
            const saved = await queueDraftSave(updatingDraft)
            if (!saved || saved.updateIdempotencyKey !== idempotencyKey) throw new Error('无法保存更新标识；本机内容已保留。')
          }
          let refreshed: BackendOrderResponse
          if (updatingDraft) {
            setPendingUpdateConfirmation(true)
            refreshed = await confirmPendingUpdate(updatingDraft)
          } else {
            if (offlineIdentity.orderNotesEnabled) throw new Error('本机草稿尚未准备完成，请稍后重试。')
            // Preserve the existing non-offline legacy Store path.
            const result = await submitOrderUpdate(order.id, idempotencyKey, newItems, catalogItems)
            refreshed = result.order
            lastConfirmedUpdateBatchIdRef.current = result.update_batch_id
            setOrder(refreshed); setStagedItems(mapServerItems(refreshed))
            updateIdempotencyKeyRef.current = null
          }
          recordSubmit('SUCCEEDED')
          return refreshed
        } catch (mutationError) {
          setError(mutationError instanceof Error ? mutationError.message : 'Order update failed')
          recordSubmit('FAILED', mutationError)
          throw mutationError
        } finally {
          setSaving(false)
          submitInFlightRef.current = false
        }
      }
      setSaving(true)
      setError(null)
      try {
        const draft = localDraftRef.current
        if (!draft) throw new Error('本机草稿尚未准备完成，请稍后重试。')
        if (draft.menuRevision <= 0) throw new Error('菜单版本不可用，请先重新加载菜单。')

        let queued = await readOrderOutboxRecord(
          draft.accountId,
          draft.organizationId,
          draft.storeId,
          draft.clientOrderId,
        )
        if (queued && isMenuCompatibilityFailure(queued.lastErrorCode)) {
          queued = recoverMenuCompatibilityOutboxRecord(
            queued,
            await buildRecoverySubmitPayload(draft, session.items, catalogItems, {
              accountId: draft.accountId,
              organizationId: draft.organizationId,
              storeId: draft.storeId,
            }),
          )
        }
        if (queued?.state === 'SUBMITTED' && queued.serverOrderId) {
          const submittedOrder = await fetchOrderDetail(queued.serverOrderId)
          setOrder(submittedOrder)
          setOrderNotes(offlineIdentity.orderNotesEnabled ? readOrderNotes(submittedOrder, orderNotes) : undefined)
          setStagedItems(mapServerItems(submittedOrder))
          recordSubmit('SUCCEEDED')
          return submittedOrder
        }
        if (queued?.state === 'CONFLICT' || queued?.state === 'FAILED_VALIDATION') {
          setOutboxRecord(queued)
          setError(queued.lastErrorMessage ?? '服务器未接受该订单，请返回修改并重新检查。')
          recordSubmit('FAILED', new Error(queued.lastErrorCode ?? 'ORDER_SUBMIT_CONFLICT'))
          return null
        }
        if (!queued || queued.state === 'CANCELLED_LOCAL' || queued.state === 'LOCAL_DRAFT') {
          queued = createOrderOutboxRecord(
            draft,
            buildFrozenSubmitPayload(draft, session.items, catalogItems),
          )
        }
        localDraftRef.current = await saveLocalDraft({
          ...draft,
          items: session.items,
          submitState: 'QUEUED',
          payloadHash: queued.payloadHash,
          lastError: null,
          nextRetryAt: queued.nextRetryAt,
        })
        queued = await saveOrderOutboxRecord(queued)
        setOutboxRecord(queued)

        const result = await processOrderOutboxRecord(queued)
        if (result.record) setOutboxRecord(result.record)
        if (result.order) {
          setOrder(result.order)
          setOrderNotes(offlineIdentity.orderNotesEnabled ? readOrderNotes(result.order, orderNotes) : undefined)
          setStagedItems(mapServerItems(result.order))
          recordSubmit('SUCCEEDED')
          return result.order
        }
        kickOrderOutboxProcessor()
        if (result.record?.state === 'CONFLICT' || result.record?.state === 'FAILED_VALIDATION') {
          setError(result.record.lastErrorMessage ?? '订单未被服务器接受，请人工检查。')
          recordSubmit('FAILED', new Error(result.record.lastErrorCode ?? 'ORDER_SUBMIT_CONFLICT'))
        } else {
          recordSubmit('FAILED', new Error(result.record?.lastErrorCode ?? 'ORDER_QUEUED'))
        }
        return null
      } catch (mutationError) {
        setError(mutationError instanceof Error ? mutationError.message : '订单加入本机提交队列失败')
        recordSubmit('FAILED', mutationError)
        throw mutationError
      } finally {
        setSaving(false)
        submitInFlightRef.current = false
      }
    },
    retryQueuedOrder: async () => {
      if (!outboxRecord || outboxRecord.state === 'SUBMITTED') return outboxRecord
      const queued = await saveOrderOutboxRecord({
        ...outboxRecord,
        state: 'QUEUED',
        nextRetryAt: new Date().toISOString(),
        lastErrorCode: null,
        lastErrorMessage: null,
      })
      setOutboxRecord(queued)
      kickOrderOutboxProcessor()
      return queued
    },
    returnQueuedOrderToDraft: async () => {
      if (!outboxRecord || !localDraftRef.current) return
      const latest = await readOrderOutboxRecord(
        outboxRecord.accountId,
        outboxRecord.organizationId,
        outboxRecord.storeId,
        outboxRecord.clientOrderId,
      )
      if (!latest) return
      if (latest.state === 'SUBMITTING' || latest.state === 'FAILED_RETRYABLE') {
        const message = '服务器是否已接单尚未确认，不能修改或取消。请先立即重试以确认原订单。'
        setError(message)
        throw new Error(message)
      }
      const cancelled = await saveOrderOutboxRecord({
        ...latest,
        state: 'CANCELLED_LOCAL',
        nextRetryAt: null,
      })
      setOutboxRecord(cancelled)
      const shouldRotateIdentity = latest.state === 'CONFLICT' || latest.state === 'FAILED_VALIDATION'
      const editableDraft = shouldRotateIdentity
        ? reopenRejectedLocalDraft(localDraftRef.current)
        : {
            ...localDraftRef.current,
            submitState: 'LOCAL_DRAFT' as const,
            lastError: null,
            nextRetryAt: null,
          }
      localDraftRef.current = await saveLocalDraft(editableDraft)
      setLocalDraftId(localDraftRef.current.localDraftId)
      setClientOrderId(localDraftRef.current.clientOrderId)
      if (shouldRotateIdentity) setOutboxRecord(null)
      setError(null)
    },
    refreshOrder: async () => {
      if (!order) {
        kickOrderOutboxProcessor()
        return null
      }
      return runMutation(() => fetchOrderDetail(order.id))
    },
    updateHeader: async (nextPickupLabel: string | null) => {
      if (localDraftRef.current?.updatePayload) {
        throw new Error('请先重试更新订单以确认上次更新；本机内容已保留。')
      }
      if (isDraftOrder) {
        requireLocalDraftEditable()
        if (localDraftRef.current) {
          localDraftRef.current = {
            ...localDraftRef.current,
            context: {
              ...localDraftRef.current.context,
              pickupNo: orderType === 'pickup' ? nextPickupLabel : null,
            },
          }
          await flushLocalDraft()
        }
        return order
      }
      if (!order) return null
      return runMutation(() => updateEditableOrderHeader(order.id, {
        orderType,
        tableNo: orderType === 'dine_in' ? slotLabel : null,
        pickupNo: orderType === 'pickup' ? nextPickupLabel : null,
      }))
    },
  }
}
