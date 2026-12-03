import { act, create, type ReactTestInstance, type ReactTestRenderer } from 'react-test-renderer'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { buildFrozenSubmitPayload, mapServerOrderItems } from '../../../hooks/useDraftOrder'
import { appI18n } from '../../../i18n/engine'
import { createLocalDraftRecord } from '../../../offline/localDrafts'
import { beginOrderOutboxAttempt, createOrderOutboxRecord } from '../../../offline/orderOutbox'
import type { FixedCombo } from '../../../services/alloFixedComboService'
import type { TemplateOption, TemplateOptionGroup } from '../../../services/templatePlatformService'
import type { BackendOrderItemResponse, MenuItem } from '../../../types/ordering'
import { FixedComboModal } from './FixedComboModal'
import { OrderLineItemRow } from './OrderLineItemRow'

vi.mock('../../../hooks/useIpadLandscape', () => ({ useIpadLandscape: () => true }))

function dish(id: number, categoryId: number, name: string, groups: TemplateOptionGroup[] = []): MenuItem {
  return { id: String(id), categoryId: String(categoryId), nameEn: name, nameZh: name, descriptionEn: '', descriptionZh: '', price: 20, optionGroups: groups }
}

function option(id: number, name: string, price = 0): TemplateOption {
  return { id, option_type: 'addon', name_en: name, name_zh: name, price_delta: price, is_active: true, option_code: name.toLowerCase(), option_group: price ? 'ADD_ON' : 'CUSTOM', parent_option_id: null, sort_order: id }
}

const c6 = dish(20, 3, 'C6 Mixed grill', [
  {
    group_instance_code: 'protein', name: 'Protein', kind: 'CUSTOM', is_active: true, required: true,
    min_select: 2, max_select: 2, selection_mode: 'MULTIPLE', sort_order: 0, default_option_ids: [],
    options: [option(11, 'Chicken'), option(12, 'Beef'), option(13, 'Pork'), option(14, 'Shrimp')],
  },
  {
    group_instance_code: 'addon', name: 'Add-ons', kind: 'ADD_ON', is_active: true, required: false,
    selection_mode: 'MULTIPLE', sort_order: 1, default_option_ids: [], options: [option(30, 'Egg', 2)],
  },
])

const menu = [
  dish(10, 1, 'Spring roll'), c6, dish(30, 5, 'Ice cream'), dish(40, 4, 'Coke'),
  dish(41, 4, 'Tea'), dish(42, 4, 'Sprite'), dish(43, 4, 'Water'),
  { ...dish(44, 4, 'Unavailable soda'), soldOut: true },
]

const family: FixedCombo = {
  id: 6, name: '06 Combo Famille', price: 69.99, enabled: true, sort_order: 3, revision: 2,
  groups: [
    { group_code: 'APPETIZERS', quantity: 2, category_ids: [1], item_ids: [] },
    { group_code: 'MAIN_COURSES', quantity: 4, category_ids: [2, 3], item_ids: [] },
    { group_code: 'DESSERTS', quantity: 1, category_ids: [5], item_ids: [] },
    { group_code: 'DRINKS', quantity: 4, category_ids: [4], item_ids: [] },
  ],
}

function text(node: ReactTestInstance): string {
  return node.children.map((child) => typeof child === 'string' ? child : text(child)).join('')
}

function serverComponent(overrides: Partial<BackendOrderItemResponse>): BackendOrderItemResponse {
  return {
    id: 1, menu_item_id: 10, item_name_snapshot_en: 'Spring roll', item_name_snapshot_zh: '春卷',
    category_code_snapshot: 'APPETIZER', station_id_snapshot: 1, quantity: 1,
    unit_price: 10, line_amount: 10, options: [], notes: null, combo_group_no: null, combo_role: null,
    is_modified_after_submit: false, modified_after_submit_at: null, added_revision: 1, order_update_batch_id: null,
    requires_kitchen_task: false, is_beverage_item: false, is_kitchen_related_item: false, station_code: null,
    task_status: null, started_at: null, ready_for_pickup_at: null, served_at: null, beverage_status: null,
    beverage_special_instructions_snapshot: null, beverage_started_at: null, beverage_ready_at: null,
    beverage_served_at: null, beverage_cancelled_at: null,
    ...overrides,
  }
}

describe('Allô fixed-price combo ordering', () => {
  let view: ReactTestRenderer | undefined
  beforeEach(async () => {
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
    vi.stubGlobal('document', { body: { style: { overflow: '', touchAction: '' } } })
    await appI18n.changeLanguage('en')
  })
  afterEach(() => {
    act(() => view?.unmount())
    view = undefined
    vi.unstubAllGlobals()
  })

  const button = (value: string) => view!.root.findAllByType('button').find((node) => text(node).includes(value))
  const click = async (value: string) => {
    const target = button(value)
    expect(target, value).toBeDefined()
    expect(target!.props.disabled, value).toBeFalsy()
    await act(async () => target!.props.onClick())
  }

  it('keeps one base price when editing a hydrated server draft and uses confirmed effective add-on quantities', async () => {
    const combo: FixedCombo = {
      ...family, id: 9, name: 'Server combo', price: 20,
      groups: [
        { group_code: 'APPETIZERS', quantity: 1, category_ids: [1], item_ids: [] },
        { group_code: 'DRINKS', quantity: 1, category_ids: [4], item_ids: [] },
      ],
    }
    const snapshot = { id: combo.id, name: combo.name, price: combo.price, revision: combo.revision, group_id: 'real-combo' }
    const rows = [
      serverComponent({ bogo: true, line_amount: 14, fixed_combo: { ...snapshot, group_code: 'APPETIZERS', position: 0 },
        options: [{ id: 30, option_id: 30, option_code_snapshot: 'egg', option_type_snapshot: 'addon', option_group_snapshot: 'ADD_ON',
          parent_option_id_snapshot: null, option_name_snapshot_en: 'Egg', option_name_snapshot_zh: '蛋', quantity: 1, price_delta: 2,
          effective_total_quantity: 1 }] }),
      serverComponent({ id: 2, menu_item_id: 40, item_name_snapshot_en: 'Coke', fixed_combo: { ...snapshot, group_code: 'DRINKS', position: 1 } }),
    ]
    const [line] = mapServerOrderItems({ status: 'draft', items: rows }, menu)
    expect(line.lineSubtotal).toBe(24)
    expect(line.fixedCombo?.components.map(({ line: component }) => component.lineSubtotal)).toEqual([4, 0])
    const onSave = vi.fn()
    await act(async () => { view = create(<FixedComboModal combo={combo} items={menu}
      initialComponents={line.fixedCombo?.components} editing allowBogo onSave={onSave} onClose={vi.fn()} />) })
    await click('Update combo')
    expect(onSave.mock.calls[0][0].lineSubtotal).toBe(24)

    const [confirmed] = mapServerOrderItems({ status: 'submitted', items: rows }, menu)
    await act(async () => { view!.update(<OrderLineItemRow item={confirmed} onIncrement={vi.fn()}
      onDecrement={vi.fn()} onEdit={vi.fn()} onRemove={vi.fn()} onUpdateNote={vi.fn()} />) })
    expect(view!.root.findAllByType('p').map(text)).toContain('Egg × 1 +$2.00')
  })

  it('chooses four separately customized C6s, accepts all four drinks, and freezes one price in the outbox', async () => {
    const onSave = vi.fn()
    await act(async () => { view = create(<FixedComboModal combo={family} items={menu} allowBogo onSave={onSave} onClose={vi.fn()} />) })
    expect(button('Add combo to order')?.props.disabled).toBe(true)
    await click('Spring roll')
    await click('Spring roll')
    await click('Main courses')
    for (const [index, choices] of [['Chicken', 'Beef'], ['Pork', 'Shrimp'], ['Chicken', 'Pork'], ['Beef', 'Shrimp']].entries()) {
      await click('C6 Mixed grill')
      await click(choices[0])
      expect(button('Add to Order')?.props.disabled).toBe(true)
      expect(JSON.stringify(view!.toJSON())).toContain('1/2')
      await click(choices[1])
      if (index === 0) {
        await click('BOGO')
        await click('+')
      }
      await click('Add to Order')
    }

    await click('Desserts')
    await click('Ice cream')
    await click('Drinks')
    expect(button('Unavailable soda')).toBeUndefined()
    for (const name of ['Coke', 'Tea', 'Sprite', 'Water']) await click(name)
    expect(text(button('Drinks')!)).toContain('4/4')
    await click('Add combo to order')

    const [line] = onSave.mock.calls[0]
    expect(line.lineSubtotal).toBe(73.99)
    expect(line.fixedCombo.components).toHaveLength(11)
    const record = createLocalDraftRecord({ accountId: 7, organizationId: 1, storeId: 1 },
      { orderType: 'pickup', slotLabel: 'T1', tableLabel: 'T1', tableNo: null, pickupNo: 'T1' }, 146)
    const reloaded = JSON.parse(JSON.stringify(line))
    const frozen = buildFrozenSubmitPayload(record, [reloaded], [])
    const queued = createOrderOutboxRecord(record, frozen)
    const retry = beginOrderOutboxAttempt(queued)
    expect(retry.frozenPayload).toEqual(frozen)
    expect(retry.payloadHash).toBe(queued.payloadHash)
    expect(frozen.expected_subtotal_amount).toBe(73.99)
    expect(frozen.items).toHaveLength(1)
    const parent = frozen.items[0]
    expect(parent).not.toHaveProperty('menu_item_id')
    expect(parent).toMatchObject({ quantity: 1, fixed_combo_id: 6, fixed_combo_revision: 2 })
    if (!('fixed_combo_components' in parent)) throw new Error('Expected fixed combo')
    expect(parent.fixed_combo_components.filter((entry) => entry.menu_item_id === 20).map((entry) => ({
      choices: entry.options.map((choice) => choice.option_id), bogo: entry.bogo,
    }))).toEqual([
      { choices: [11, 12, 30], bogo: true },
      { choices: [13, 14], bogo: undefined },
      { choices: [11, 13], bogo: undefined },
      { choices: [12, 14], bogo: undefined },
    ])
  })
})
