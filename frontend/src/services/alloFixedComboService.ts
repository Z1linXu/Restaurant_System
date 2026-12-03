import { apiRequest } from './apiClient'

export const fixedComboGroupCodes = ['APPETIZERS', 'MAIN_COURSES', 'DESSERTS', 'DRINKS'] as const
export type FixedComboGroupCode = typeof fixedComboGroupCodes[number]

export interface FixedComboGroup {
  group_code: FixedComboGroupCode
  quantity: number
  category_ids: number[]
  item_ids: number[]
}

export interface FixedComboConfig {
  name: string
  name_zh?: string | null
  name_fr?: string | null
  price: number
  enabled: boolean
  sort_order: number
  groups: FixedComboGroup[]
}

export interface FixedCombo extends FixedComboConfig {
  id: number
  revision: number
}

function path(storeId: number) {
  return `/api/v1/allo/stores/${storeId}/fixed-combos`
}

export function fetchFixedCombos(storeId: number, manage = false, signal?: AbortSignal) {
  return apiRequest<FixedCombo[]>(`${path(storeId)}${manage ? '?manage=true' : ''}`, { signal })
}

export function saveFixedCombo(storeId: number, payload: FixedComboConfig & { id?: number; revision?: number }) {
  const { id, ...body } = payload
  return apiRequest<FixedCombo>(id == null ? path(storeId) : `${path(storeId)}/${id}`, {
    method: id == null ? 'POST' : 'PUT',
    body: JSON.stringify(body),
  })
}
