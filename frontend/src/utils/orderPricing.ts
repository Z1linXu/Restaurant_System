import type { ChoiceOption, ItemCustomizationDraft, MenuItem, OrderLineOptionSnapshot } from '../types/ordering'
import { resolveComboGroupOptionId } from './comboSelection'
import { activeTemplateGroups, templateChoiceOption } from './templateCustomization'

export interface OrderOptionPayload {
  option_id: number
  quantity: number
  option_type_snapshot?: string | null
  option_code_snapshot?: string | null
  option_group_snapshot?: string | null
  parent_option_id_snapshot?: number | null
  option_name_snapshot_zh?: string
  option_name_snapshot_en?: string
  option_price_snapshot?: number
}

export function mapOptions(draft: ItemCustomizationDraft, menuItem?: MenuItem) {
  const optionPayloads: OrderOptionPayload[] = []
  const optionsById = menuItem ? collectMenuItemOptions(menuItem) : new Map<string, ChoiceOption>()
  const pushedOptionIds = new Set<string>()

  const pushOption = (optionId: string | undefined, quantity = 1) => {
    if (!optionId) {
      return
    }
    if (pushedOptionIds.has(optionId)) {
      return
    }
    pushedOptionIds.add(optionId)
    const option = optionsById.get(optionId)
    const payload: OrderOptionPayload = {
      option_id: Number(optionId),
      quantity,
    }
    if (option) {
      payload.option_type_snapshot = option.optionType ?? null
      payload.option_code_snapshot = option.optionCode ?? null
      payload.option_group_snapshot = option.optionGroup ?? null
      payload.parent_option_id_snapshot = option.parentOptionId == null ? null : Number(option.parentOptionId)
      payload.option_name_snapshot_zh = option.labelZh
      payload.option_name_snapshot_en = option.labelEn
      payload.option_price_snapshot = option.priceDelta ?? 0
    }
    optionPayloads.push(payload)
  }

  if (menuItem?.optionGroups != null) {
    for (const group of activeTemplateGroups(menuItem)) {
      for (const [id, quantity] of Object.entries(draft.groupSelections?.[group.group_instance_code] ?? {})) {
        if (quantity > 0) pushOption(id, quantity)
      }
    }
  }

  pushOption(draft.sizeId)
  pushOption(draft.soupBaseId)
  pushOption(draft.noodleTypeId)
  pushOption(draft.spicyLevelId)

  if (draft.comboEnabled) {
    pushOption(menuItem?.customization?.combo?.optionId)
    const comboGroups = menuItem?.customization?.combo?.groups ?? []
    if (comboGroups.length) {
      comboGroups.forEach((group) => {
        pushOption(resolveComboGroupOptionId(draft, group))
      })
    } else {
      pushOption(draft.comboEggId ?? menuItem?.customization?.combo?.eggs[0]?.id)
      pushOption(draft.comboSideId ?? menuItem?.customization?.combo?.sides[0]?.id)
    }
    draft.comboSideRemoveIds.forEach((optionId) => pushOption(optionId))
  }

  draft.removeIds.forEach((optionId) => pushOption(optionId))

  Object.entries(draft.addOnQuantities).forEach(([optionId, quantity]) => {
    if (quantity > 0) {
      pushOption(optionId, quantity)
    }
  })

  return optionPayloads
}

function collectMenuItemOptions(menuItem: MenuItem) {
  const options = [
    ...(menuItem.optionGroups ?? []).flatMap((group) => group.options.filter((option) => option.id != null).map(templateChoiceOption)),
    ...(menuItem.customization?.sizes?.options ?? []),
    ...(menuItem.customization?.soupBases?.options ?? []),
    ...(menuItem.customization?.noodleTypes ?? []),
    ...(menuItem.customization?.spicyLevels ?? []),
    ...(menuItem.customization?.combo?.option ? [menuItem.customization.combo.option] : []),
    ...(menuItem.customization?.combo?.groups.flatMap((group) => group.options) ?? []),
    ...(menuItem.customization?.combo?.eggs ?? []),
    ...(menuItem.customization?.combo?.sides ?? []),
    ...(menuItem.customization?.combo?.sideRemoveOptions ?? []),
    ...(menuItem.customization?.addOns ?? []),
    ...(menuItem.customization?.removeOptions ?? []),
  ]
  return new Map(options.map((option) => [option.id, option]))
}

export function buildOptionSnapshots(menuItem: MenuItem, draft: ItemCustomizationDraft): OrderLineOptionSnapshot[] {
  const optionsById = collectMenuItemOptions(menuItem)
  return mapOptions(draft, menuItem).map(({ option_id, quantity }) => {
    const option = optionsById.get(String(option_id))
    if (!option) throw new Error(`菜单缓存缺少选项 ${option_id}，请重新选择该菜品。`)
    return {
      optionId: option.id,
      optionType: option.optionType ?? null,
      optionCode: option.optionCode ?? null,
      optionGroup: option.optionGroup ?? null,
      parentOptionId: option.parentOptionId ?? null,
      nameEn: option.labelEn,
      nameZh: option.labelZh,
      ...(option.labelFr ? { nameFr: option.labelFr } : {}),
      priceDelta: option.priceDelta ?? 0,
      quantity,
    }
  })
}

export function isAddOnOption(type: string | null | undefined, group?: string | null) {
  return type?.trim().toLowerCase() === 'addon' || group === 'ADD_ON'
}

// Catalog prices have two decimal places; sum integer cents before multiplying quantity.
export function calculateSnapshotLineSubtotal(
  basePrice: number,
  quantity: number,
  options: (Pick<OrderLineOptionSnapshot, 'priceDelta' | 'quantity'> & { optionType?: string | null; optionGroup?: string | null })[],
  bogo = false,
) {
  const unitCents = Math.round(basePrice * 100) + options.reduce((sum, option) => {
    const servings = bogo && isAddOnOption(option.optionType, option.optionGroup) && option.priceDelta > 0 ? 2 : 1
    return sum + Math.round(option.priceDelta * 100) * option.quantity * servings
  }, 0)
  return unitCents * quantity / 100
}

export function calculateComboComponentSubtotal(
  options: Pick<OrderLineOptionSnapshot, 'optionType' | 'optionGroup' | 'priceDelta' | 'quantity'>[],
  bogo = false,
) {
  return calculateSnapshotLineSubtotal(0, 1, options.filter(
    (option) => isAddOnOption(option.optionType, option.optionGroup),
  ), bogo)
}

export function calculateDraftLineSubtotal(menuItem: MenuItem | undefined, draft: ItemCustomizationDraft, comboComponent = false) {
  if (!menuItem) return 0
  const options = mapOptions(draft, menuItem).map((option) => ({
    optionType: option.option_type_snapshot ?? null,
    optionGroup: option.option_group_snapshot ?? null,
    priceDelta: option.option_price_snapshot ?? 0,
    quantity: option.quantity,
  }))
  if (comboComponent) return calculateComboComponentSubtotal(options, draft.bogo)
  return calculateSnapshotLineSubtotal(menuItem.price, draft.quantity, options, draft.bogo)
}
