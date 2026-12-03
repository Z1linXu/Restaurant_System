import type { FixedComboGroupCode } from '../services/alloFixedComboService'
import type { TemplateOptionGroup } from '../services/templatePlatformService'

export interface LocalizedText {
  en: string
  zh: string
  fr?: string | null
}

export interface ChoiceOption {
  id: string
  labelEn: string
  labelZh: string
  labelFr?: string | null
  priceDelta?: number
  optionType?: string
  optionCode?: string | null
  optionGroup?: string | null
  parentOptionId?: string | null
  sortOrder?: number | null
  sideItemRemoveOptions?: ChoiceOption[]
}

export interface MenuCategory {
  id: string
  labelEn: string
  labelZh: string
  labelFr?: string | null
  code?: string
}

export interface ComboChoiceGroup {
  groupId?: string
  groupCode: string
  labelEn: string
  labelZh: string
  labelFr?: string | null
  selectionRule: 'EXACTLY_ONE' | 'OPTIONAL_ONE' | string
  required: boolean
  defaultOptionId?: string
  options: ChoiceOption[]
}

export interface MenuItemCustomizationConfig {
  sizes?: {
    required: boolean
    options: ChoiceOption[]
  }
  soupBases?: {
    required: boolean
    options: ChoiceOption[]
  }
  noodleTypes?: ChoiceOption[]
  spicyLevels?: ChoiceOption[]
  combo?: {
    option?: ChoiceOption
    optionId?: string
    upcharge: number
    groups: ComboChoiceGroup[]
    eggs: ChoiceOption[]
    sides: ChoiceOption[]
    sideRemoveOptions: ChoiceOption[]
  }
  addOns?: ChoiceOption[]
  removeOptions?: ChoiceOption[]
}

export interface MenuItem {
  refillCategoryCode?: 'NOODLE' | 'RICE' | null
  /** Undefined keeps the legacy customization path; [] explicitly enables group-free ordering. */
  optionGroups?: TemplateOptionGroup[]
  id: string
  sku?: string
  sortOrder?: number | null
  categoryId: string
  categoryCode?: string
  stationId?: string
  itemType?: string
  nameEn: string
  nameZh: string
  nameFr?: string | null
  descriptionEn: string
  descriptionZh: string
  price: number
  isActive?: boolean
  soldOut?: boolean
  badge?: LocalizedText
  customization?: MenuItemCustomizationConfig
}

export interface OrderLineOptionSnapshot {
  optionId: string
  optionType: string | null
  optionCode: string | null
  optionGroup: string | null
  parentOptionId: string | null
  nameEn: string
  nameZh: string
  nameFr?: string | null
  priceDelta: number
  quantity: number
  effectiveTotalQuantity?: number
}

export interface ItemSelectionState {
  bogo?: boolean
  groupSelections?: Record<string, Record<string, number>>
  sizeId?: string
  soupBaseId?: string
  noodleTypeId?: string
  spicyLevelId?: string
  comboEnabled: boolean
  comboEggId?: string
  comboSideId?: string
  comboSelections: Record<string, string | undefined>
  comboSideRemoveIds: string[]
  addOnQuantities: Record<string, number>
  removeIds: string[]
  quantity: number
  notes: string
}

export interface FixedComboComponent {
  groupCode: FixedComboGroupCode
  line: OrderLineItem
}

export interface FixedComboLine {
  id: number
  revision?: number
  components: FixedComboComponent[]
}

export interface OrderLineItem {
  fixedCombo?: FixedComboLine
  id: string
  menuItemId: string
  nameEn: string
  nameZh: string
  nameFr?: string | null
  quantity: number
  unitPrice: number
  lineSubtotal: number
  categoryCodeSnapshot?: string | null
  stationIdSnapshot?: string | null
  skuSnapshot?: string | null
  itemTypeSnapshot?: string | null
  optionSnapshots?: OrderLineOptionSnapshot[]
  selection: ItemSelectionState
  summaryTags: LocalizedText[]
  notes: string
  locked?: boolean
}

export interface OrderSession {
  orderNotes?: string
  orderId: string
  slotLabel: string
  tableLabel: string
  status: 'draft' | 'submitted' | 'preparing'
  isModifiedAfterSubmit: boolean
  items: OrderLineItem[]
}

export interface ItemCustomizationDraft extends ItemSelectionState {
  itemId?: string
}

export interface BackendMenuCatalogResponse {
  success: boolean
  message: string
  data: BackendMenuCatalog
}

export interface BackendMenuCatalog {
  store_id: number
  organization_id: number
  menu_revision: number
  generated_at: string
  catalog_version: string
  combo_metadata_version: string
  content_hash: string
  tax_policy: {
    rate: number
    label: string
    version: string
  }
  pricing_policy?: {
    store_id: number
    policy_revision: number
    size_small_delta: number
    size_regular_delta: number
    size_large_delta: number
    combo_delta: number
  }
  combo_configuration?: BackendStoreComboConfiguration
  categories: BackendMenuCategory[]
}

export interface BackendStoreComboConfiguration {
  store_id: number
  menu_revision: number
  groups: BackendStoreComboConfigurationGroup[]
}

export interface BackendStoreComboConfigurationGroup {
  group_id?: number | null
  group_code?: string | null
  component_group: 'COMBO_EGG' | 'COMBO_SIDE' | string
  name_zh: string
  name_en: string
  name_fr?: string | null
  selection_rule?: 'EXACTLY_ONE' | 'OPTIONAL_ONE' | string
  required?: boolean
  enabled?: boolean
  display_order?: number | null
  default_component_code: string | null
  components: BackendStoreComboComponent[]
}

export interface BackendStoreComboComponent {
  id?: number | null
  group_id?: number | null
  component_group: 'COMBO_EGG' | 'COMBO_SIDE' | string
  component_code: string
  name_zh: string
  name_en: string
  name_fr?: string | null
  enabled: boolean
  display_order: number
  is_default: boolean
  linked_menu_item_id?: number | null
  linked_menu_item_sku?: string | null
  linked_menu_item_name_zh?: string | null
  linked_menu_item_name_en?: string | null
  business_behavior?: string | null
}

export interface BackendMenuCategory {
  id: number
  code: string
  name_zh: string
  name_en: string
  name_fr?: string | null
  sort_order: number | null
  is_active: boolean
  items: BackendMenuItem[]
}

export interface BackendMenuItem {
  refill_category_code?: 'NOODLE' | 'RICE' | null
  option_groups?: TemplateOptionGroup[] | null
  id: number
  category_id: number
  station_id: number
  name_zh: string
  name_en: string
  name_fr?: string | null
  sku: string
  item_type: string
  base_price: number
  is_active: boolean
  is_sold_out: boolean
  sort_order: number | null
  default_combo_egg_component_code?: string | null
  options: BackendMenuOption[]
}

export interface BackendMenuOption {
  id: number
  option_type: 'size' | 'soup_base' | 'noodle_type' | 'addon' | 'remove' | 'spicy_level' | string
  option_code: string | null
  option_group: string | null
  parent_option_id: number | null
  sort_order: number | null
  name_zh: string
  name_en: string
  name_fr?: string | null
  price_delta: number
  is_active: boolean
  side_item_remove_options?: BackendMenuOption[]
}

export interface OrderingCatalog {
  storeId: string
  organizationId: string
  menuRevision: number
  generatedAt: string
  contentHash: string
  taxPolicy: BackendMenuCatalog['tax_policy']
  pricingPolicy?: BackendMenuCatalog['pricing_policy']
  comboConfiguration?: BackendStoreComboConfiguration
  categories: MenuCategory[]
  items: MenuItem[]
}

export interface BackendApiResponse<T> {
  success: boolean
  message: string
  data: T
  error_code?: string | null
}

export interface BackendFrontdeskOrderBoardItem {
  order_id: number
  order_no: string
  order_type: string
  table_no: string | null
  table_display_name?: string | null
  pickup_no: string | null
  order_status: string
  is_modified_after_submit: boolean
  modified_after_submit_at: string | null
  submitted_at: string | null
  updated_at: string | null
  total_item_count: number
  ready_item_count: number
  beverage_pending_count: number
  kitchen_pending_count: number
  total_amount: number
}

export interface BackendOrderResponse {
  order_notes?: string | null
  id: number
  order_no: string
  status: string
  store_id: number
  created_by: number
  order_type: string
  table_no: string | null
  table_display_name?: string | null
  pickup_no: string | null
  subtotal_amount: number
  financial_version?: number
  financial_adjusted?: boolean
  discount_type?: string | null
  discount_value?: number | null
  discount_name?: string | null
  net_amount?: number
  tax_amount?: number
  discount_amount: number
  total_amount: number
  submitted_at: string | null
  ready_at: string | null
  completed_at: string | null
  is_modified_after_submit: boolean
  modified_after_submit_at: string | null
  modified_after_submit_by: number | null
  current_revision: number
  created_at: string
  updated_at: string
  items: BackendOrderItemResponse[]
  beverage_items: BackendOrderItemResponse[]
  kitchen_items: BackendOrderItemResponse[]
}

export interface BackendFixedComboSnapshot {
  group_id: string
  id: number
  name: string
  name_zh?: string | null
  name_fr?: string | null
  price: number
  position: number
  group_code: FixedComboGroupCode
  revision: number
}

export interface BackendOrderItemResponse {
  bogo?: boolean
  fixed_combo?: BackendFixedComboSnapshot | null
  id: number
  menu_item_id: number
  category_code_snapshot: string | null
  station_id_snapshot?: number | null
  item_sku_snapshot?: string | null
  item_name_snapshot_zh: string
  item_name_snapshot_en: string
  item_name_snapshot_fr?: string | null
  quantity: number
  unit_price: number
  line_amount: number
  combo_group_no: number | null
  combo_role: string | null
  notes: string | null
  is_modified_after_submit: boolean
  modified_after_submit_at: string | null
  added_revision: number | null
  order_update_batch_id: number | null
  requires_kitchen_task: boolean
  is_beverage_item: boolean
  is_kitchen_related_item: boolean
  station_code: string | null
  task_status: string | null
  started_at: string | null
  ready_for_pickup_at: string | null
  served_at: string | null
  beverage_status: string | null
  beverage_special_instructions_snapshot: string | null
  beverage_started_at: string | null
  beverage_ready_at: string | null
  beverage_served_at: string | null
  beverage_cancelled_at: string | null
  options: BackendOrderItemOptionResponse[]
}

export interface BackendOrderUpdateResponse {
  order: BackendOrderResponse
  update_batch_id: number
  revision: number
  already_processed: boolean
}

export interface OrderPrintOption {
  module_code: string
  label: string
  available: boolean
  unavailable_reason: string | null
}

export interface BackendOrderItemOptionResponse {
  id: number
  option_id: number
  option_type_snapshot: string
  option_code_snapshot: string | null
  option_group_snapshot: string | null
  parent_option_id_snapshot: number | null
  option_name_snapshot_zh: string
  option_name_snapshot_en: string
  option_name_snapshot_fr?: string | null
  price_delta: number
  quantity: number
  effective_total_quantity?: number
}

export type SplitBillCount = 1 | 2 | 3 | 4
export type SplitMode = 'UNASSIGNED' | 'SINGLE' | 'SHARED'
export type SharedMethod = 'EQUAL' | 'MANUAL'
export type BillId = 'A' | 'B' | 'C' | 'D'

export interface ItemAllocationUnassigned {
  mode: 'UNASSIGNED'
}

export interface ItemAllocationSingle {
  mode: 'SINGLE'
  billId: BillId
}

export interface ItemAllocationSharedParticipant {
  billId: BillId
  amount: number
}

export interface ItemAllocationShared {
  mode: 'SHARED'
  method: SharedMethod
  participants: ItemAllocationSharedParticipant[]
}

export type ItemAllocation = ItemAllocationUnassigned | ItemAllocationSingle | ItemAllocationShared
