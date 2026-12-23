import { act, create, type ReactTestRenderer } from 'react-test-renderer'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { appI18n } from '../../i18n/engine'
import { AlloOrderActions } from './AlloOrderActions'
import { AlloCheckout } from './AlloCheckout'
import { AlloPaymentDetail } from './AlloPaymentDetail'
import { salesApi, type Adjustment, type FinancialDetail } from './alloSalesService'

vi.mock('./alloSalesService', async (importOriginal) => ({
  ...await importOriginal<typeof import('./alloSalesService')>(),
  notifySalesChanged: vi.fn(),
  salesApi: vi.fn(),
}))

let renderer: ReactTestRenderer | undefined
const before = { gross: 48, discount: 0, net: 48, tax: 7.19, total: 55.19, collected: 55.19 }
const after = { gross: 48, discount: 12, net: 36, tax: 5.39, total: 41.39, collected: 41.39 }
const detail: FinancialDetail = {
  order: { id: 1, current_revision: 4, status: 'completed', order_notes: null, discount_type: null, discount_name: null, discount_coupon_id: null },
  amounts: before,
  item_discount_amount: 0,
  order_discount_amount: 0,
  items: [{
    id: 17, quantity: 2, voided_quantity: 0, combo_role: null, combo_group_no: null, status: 'completed',
    item_sku_snapshot: 'AN_C1', item_name_snapshot_zh: '炸鸡排饭', item_name_snapshot_en: 'Chicken rice',
    item_name_snapshot_fr: 'Riz au poulet', notes: null, line_amount: 48, effective_line_amount: 48, options: [],
  }],
  editable: true,
  business_date: '2026-12-03',
  adjustments: [],
  printing_notice: '',
}

it('ignores a late payment correction after switching to a different order', async () => {
  const settled:FinancialDetail = {...detail, order:{...detail.order,store_id:1}, can_correct_payment:true,
    payment:{method:'CARD',received:55.19,paid_at:null,payment_date:null,actor_name:null,coupon_amount:0,coupon_name:null,version:1}}
  let finish!: (d:FinancialDetail) => void
  vi.mocked(salesApi).mockImplementationOnce(() => new Promise<FinancialDetail>(resolve => { finish=resolve }))
  const onChanged=vi.fn()
  await act(async () => { renderer=create(<AlloPaymentDetail detail={settled} store={1} onChanged={onChanged}/>) })
  const buttons = renderer!.root.findAllByType('button')
  expect(buttons.some(b => b.children.join('') === 'Print final receipt')).toBe(true)
  await act(async () => { buttons.find(b => b.children.join('').includes('Correct to'))!.props.onClick() })
  const next={...settled,order:{...settled.order,id:2}}
  await act(async () => { renderer!.update(<AlloPaymentDetail detail={next} store={1} onChanged={onChanged}/>) })
  await act(async () => { finish(settled) })
  expect(onChanged).not.toHaveBeenCalled()
})

beforeEach(async () => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  vi.stubGlobal('navigator', { onLine: true })
  await appI18n.changeLanguage('en')
})
afterEach(async () => {
  if (renderer) await act(async () => renderer?.unmount())
  renderer = undefined
  vi.unstubAllGlobals()
  vi.clearAllMocks()
})

it('previews one of two servings, reuses its request on confirmation, and offers whole-order $10 separately', async () => {
  vi.mocked(salesApi).mockImplementation(async (_store, path, body) => {
    if (path === '/orders/1') return detail
    if (path.endsWith('/adjustments')) return {
      ...detail,
      order: { ...detail.order, current_revision: 5 },
      amounts: after,
      item_discount_amount: 12,
      items: detail.items.map(item => ({ ...item, half_discount_quantity: 1, half_discount_amount: 12, net_line_amount: 36 })),
    }
    if (path.endsWith('/preview')) {
      if ((body as Adjustment).action === 'DISCOUNT') return { before: after, after, items: [], discount_name: '$10 OFF' }
      return {
        before, after,
        items: [{ name: 'Chicken rice', quantity: 1, gross: 48, half_discount_amount_after: 12, net: 36 }],
        discount_name: '',
      }
    }
    return []
  })

  const changed = vi.fn()
  await act(async () => { renderer = create(<AlloOrderActions store={1} id={1} onClose={() => {}} onChanged={changed} />) })

  async function click(text: string) {
    const button = renderer!.root.findAllByType('button').find(node => node.children.join('') === text)
    expect(button).toBeDefined()
    await act(async () => button!.props.onClick())
  }

  await click('加折扣')
  await click('Item 50% OFF')
  await act(async () => renderer!.root.findByType('input').props.onChange({ target: { checked: true } }))
  await click('Preview discount')
  const preview = vi.mocked(salesApi).mock.calls.find(([, path]) => path === '/orders/1/preview')?.[2]
  expect(preview).toMatchObject({
    action: 'ITEM_HALF_OFF', expected_revision: 4, items: [{ item_id: 17, quantity: 1 }],
  })
  expect(JSON.stringify(renderer!.toJSON())).toContain('$12.00')
  await click('确认执行')
  expect(salesApi).toHaveBeenCalledWith(1, '/orders/1/adjustments', preview)
  expect(changed).toHaveBeenCalledOnce()
  expect(JSON.stringify(renderer!.toJSON())).toContain('50% OFF')

  await click('加折扣')
  await click('Order $10 OFF')
  expect(salesApi).toHaveBeenLastCalledWith(1, '/orders/1/preview', expect.objectContaining({
    action: 'DISCOUNT', expected_revision: 5, discount_type: 'AMOUNT', discount_value: 10, discount_name: '$10 OFF',
  }))
})

it.each([['CARD', '刷卡'], ['CASH', '现金']] as const)('shows the %s correction before committing the same preview', async (method, tender) => {
  const paid = {...detail, payment:{method,received:55.19,version:3}}
  vi.mocked(salesApi).mockImplementation(async (_store, path) => {
    if (path === '/orders/1') return paid
    if (path.endsWith('/preview')) return { before, after, items: [], sync_tender: true }
    if (path.endsWith('/adjustments')) return {...paid,amounts:after,payment:{method,received:after.total,version:4}}
    return []
  })
  await act(async () => { renderer = create(<AlloOrderActions store={1} id={1} onClose={()=>{}} onChanged={()=>{}}/>) })
  const click = (name:string) => act(async () => {
    renderer!.root.findAllByType('button').find(button=>button.children.join('')===name)!.props.onClick()
  })
  await click('加折扣')
  await click('Order 50% OFF')
  const preview=vi.mocked(salesApi).mock.calls.find(([,path])=>path.endsWith('/preview'))![2]
  expect(preview).toMatchObject({expected_payment_version:3,expected_revision:4,action:'DISCOUNT'})
  expect(renderer!.root.findAllByType('p').some(p=>p.children.join('').includes('同步更正'+tender+'登记 · $55.19 → $41.39'))).toBe(true)
  await click('确认执行')
  expect(salesApi).toHaveBeenCalledWith(1,'/orders/1/adjustments',preview)
  expect(vi.mocked(salesApi).mock.calls.some(([,path])=>path.endsWith('/checkout'))).toBe(false)
})

it('shows a rounded cash payment as settled with the final receipt available', async () => {
  const settled:FinancialDetail = {...detail, payment_due:55.20, cash_total:55.20,
    payment:{method:'CASH',received:55.20,cash_rounding:0.01,paid_at:null,payment_date:null,actor_name:null,coupon_amount:0,coupon_name:null,version:1}}
  await act(async () => { renderer=create(<AlloPaymentDetail detail={settled} store={1} onChanged={vi.fn()}/>) })
  const json=JSON.stringify(renderer!.toJSON())
  expect(json).toContain('Cash rounding')
  expect(json).toContain('+$0.01')
  expect(json).toContain('Print final receipt')
  expect(json).not.toContain('Refund due')
  expect(json).not.toContain('Balance due')
})

it('quotes cash and card separately and submits the exact order total once', async () => {
  const pending={...detail, cash_total:55.20, payment:null}
  vi.mocked(salesApi).mockResolvedValueOnce(pending).mockResolvedValueOnce([]).mockResolvedValueOnce(pending)
  const paid=vi.fn()
  await act(async () => { renderer=create(<AlloCheckout store={1} target={{id:1,label:'QA',pickup:true}} onClose={vi.fn()} onPaid={paid}/>) })
  const buttons=renderer!.root.findAllByType('button')
  const cash=buttons.find(b=>b.children[0]==='Paid in cash')!
  const card=buttons.find(b=>b.children[0]==='Paid by card')!
  expect(cash.findByType('span').children).toEqual(['$55.20'])
  expect(card.findByType('span').children).toEqual(['$55.19'])
  await act(async () => { cash.props.onClick();cash.props.onClick() })
  expect(paid).toHaveBeenCalledTimes(1)
  expect(salesApi).toHaveBeenLastCalledWith(1,'/orders/1/checkout',expect.objectContaining({expected_total:55.19,method:'CASH'}))
})
