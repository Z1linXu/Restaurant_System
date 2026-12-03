import type { MenuItem } from '../../types/ordering'
import { activeTemplateGroups } from '../../utils/templateCustomization'

const QUICK_ADD_DRINK_CATEGORY_CODES = new Set(['DRINK', 'ALCOHOL', 'MILK_TEA'])
const QUICK_ADD_DRINK_ITEM_TYPES = new Set(['DRINK', 'BEVERAGE'])
const MODIFIER_PRODUCTS = new Set(['ADDON', 'ADD_ON', 'CATEGORY_ADD_ON'])

function normalizeCode(value: string | null | undefined) {
  return (value ?? '').trim().toUpperCase()
}

export function hasRequiredCustomization(item: MenuItem) {
  if (item.optionGroups != null && activeTemplateGroups(item).some((group) => group.required || (group.min_select ?? 0) > 0)) return true
  const sizeRequiresChoice = Boolean(
    item.customization?.sizes?.required
    && (item.customization.sizes.options.length > 1),
  )
  return Boolean(sizeRequiresChoice || item.customization?.soupBases?.required)
}

export function isBogoItem(item: MenuItem) {
  return !item.refillCategoryCode && !MODIFIER_PRODUCTS.has(normalizeCode(item.itemType))
    && !MODIFIER_PRODUCTS.has(normalizeCode(item.categoryCode))
}

export function isQuickAddItem(item: MenuItem, allowRiceNotes = false, offerBogo = false) {
  if (offerBogo && isBogoItem(item)) return false
  if (allowRiceNotes && /^AN_C[1-9][0-9]*$/.test(item.sku ?? '')) return false
  if (item.optionGroups != null) {
    return !activeTemplateGroups(item).some((group) => group.required || (group.min_select ?? 0) > 0 || group.options.some((option) => option.is_active)) && !item.customization?.combo
  }
  const categoryCode = normalizeCode(item.categoryCode)
  const itemType = normalizeCode(item.itemType)
  if (categoryCode === 'FRIED') {
    return !item.customization
  }
  if (QUICK_ADD_DRINK_CATEGORY_CODES.has(categoryCode) || QUICK_ADD_DRINK_ITEM_TYPES.has(itemType)) {
    return !hasRequiredCustomization(item)
  }
  return false
}
