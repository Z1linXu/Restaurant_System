import type { MenuItem, OrderLineItem } from '../../types/ordering'

/** Display convenience only. The server remains authoritative for eligibility. */
export function canShowRefill(item: MenuItem, orderType: 'dine_in' | 'pickup', lines: OrderLineItem[] | undefined) {
  if (!item.refillCategoryCode) return true
  if (orderType !== 'dine_in') return false
  const qualifies = (line: OrderLineItem) => line.quantity > 0 && line.unitPrice > 0 && line.categoryCodeSnapshot === item.refillCategoryCode
  return (lines ?? []).some((line) => line.fixedCombo
    ? line.fixedCombo.components.some(({ line: component }) => qualifies(component))
    : qualifies(line))
}
