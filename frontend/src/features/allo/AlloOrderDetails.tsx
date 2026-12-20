import { useLocale } from '../../i18n/useLocale'
import { withMenuCode } from '../../utils/menuCode'
import { AlloPaymentDetail } from './AlloPaymentDetail'
import { actionLabel, money, type Amounts, type FinancialDetail, type FinancialItem, type Ledger } from './alloSalesService'

const amountLabels: Record<keyof Amounts, string> = {
  gross: '折扣前',
  discount: '折扣',
  net: '税前净额',
  tax: '税',
  total: '含税金额',
  collected: '账面已收',
}

function parseSnapshot(value: string): Partial<Amounts> {
  try {
    return JSON.parse(value) as Amounts
  } catch {
    return {}
  }
}

function changesText(value: string) {
  try {
    const changes = JSON.parse(value) as { name: string; quantity: number }[]
    return changes.map(i => `${i.name} ×${i.quantity}`).join('、')
  } catch {
    return ''
  }
}

export function AdjustmentHistory({ rows }: { rows: Ledger[] }) {
  return (
    <div className="space-y-3">
      {rows.map(row => {
        const before = parseSnapshot(row.before_snapshot)
        const after = parseSnapshot(row.after_snapshot)
        return (
          <div className="rounded-xl bg-stone-50 p-3 text-sm" key={row.id}>
            <p>{[row.display_time, row.actor_name, row.table_no ?? row.pickup_no ?? row.order_type].filter(Boolean).join(' · ')}</p>
            <p className="font-bold">{actionLabel(row.action)} · 应收 {money(before.total)} → {money(after.total)}</p>
            {row.collected_delta !== 0 && <p>账面已收 {money(before.collected)} → {money(after.collected)}</p>}
            <p>{changesText(row.item_changes)} {row.reason}</p>
            <details>
              <summary className="min-h-10 cursor-pointer py-2">前后金额</summary>
              <dl className="grid grid-cols-2 gap-2">
                {(Object.keys(amountLabels) as (keyof Amounts)[]).map(key => (
                  <div key={key}><dt>{amountLabels[key]}</dt><dd>{money(before[key])} → {money(after[key])}</dd></div>
                ))}
              </dl>
            </details>
          </div>
        )
      })}
    </div>
  )
}

export function OrderAmounts({ amounts }: { amounts: Amounts }) {
  return (
    <dl className="my-4 grid grid-cols-2 gap-3 sm:grid-cols-3">
      {(Object.keys(amountLabels) as (keyof Amounts)[]).map(key => (
        <div key={key} className="rounded-xl bg-stone-50 p-3">
          <dt className="text-sm text-stone-600">{amountLabels[key]}</dt>
          <dd className="text-lg font-bold tabular-nums">{money(amounts[key])}</dd>
        </div>
      ))}
    </dl>
  )
}

function DeletedLabel({ removed, original }: { removed: number; original: number }) {
  if (removed <= 0) return null
  return (
    <span className="ml-2 inline-block rounded-full bg-red-100 px-2 py-0.5 text-xs font-bold text-red-900">
      已删除{removed < original ? ` ×${removed}` : ''}
    </span>
  )
}

function FinancialItemRow({ item }: { item: FinancialItem }) {
  const { label, t } = useLocale()
  return (
    <div className="rounded-[18px] bg-stone-50 px-4 py-3">
      <div className="flex items-start justify-between gap-3">
        <p className="text-lg font-bold">
          {withMenuCode(item.item_sku_snapshot, label({
            zh: item.item_name_snapshot_zh, en: item.item_name_snapshot_en, fr: item.item_name_snapshot_fr,
          }))}
          <DeletedLabel removed={item.voided_quantity} original={item.quantity} />
        </p>
        <p className="shrink-0 text-right font-semibold">
          ×{item.quantity}
          {!item.fixed_combo && <span className="ml-3 font-normal">{money(item.net_line_amount ?? item.effective_line_amount)}</span>}
        </p>
      </div>
      {item.bogo && (
        <p className="mt-1 text-sm font-semibold">
          BOGO · {label({ zh: '赠送', en: 'Free', fr: 'Offert' })} ×{item.quantity - item.voided_quantity}
        </p>
      )}
      {!!item.options.length && (
        <ul className="mt-1 space-y-1 pl-4 text-sm text-stone-700">
          {item.options.map(option => (
            <li key={option.id}>
              {label({ zh: option.option_name_snapshot_zh, en: option.option_name_snapshot_en, fr: option.option_name_snapshot_fr })}
              {' ×'}{option.quantity}
              {(option.charge_amount ?? 0) > 0 && <span className="ml-2">+{money(option.charge_amount)}</span>}
              <DeletedLabel removed={option.voided_quantity} original={option.quantity} />
            </li>
          ))}
        </ul>
      )}
      {(item.half_discount_quantity ?? 0) > 0 && (
        <p className="mt-1 text-sm font-semibold">
          {money(item.effective_line_amount)} · 50% OFF ×{item.half_discount_quantity}
          {' · −'}{money(item.half_discount_amount)} → {money(item.net_line_amount)}
        </p>
      )}
      {item.notes && <p className="mt-1 text-sm">{t('order.note')}：{item.notes}</p>}
    </div>
  )
}

export function AlloOrderItems({ detail, store, onPayment }: { detail: FinancialDetail; store?: number; onPayment?: (d:FinancialDetail)=>void }) {
  const { label } = useLocale()
  const comboGroups = new Map<string, FinancialItem[]>()
  const sections: FinancialItem[][] = []
  for (const item of detail.items) {
    if (!item.fixed_combo) {
      sections.push([item])
      continue
    }
    const id = item.fixed_combo.group_id
    const group = comboGroups.get(id)
    if (group) {
      group.push(item)
    } else {
      const children = [item]
      sections.push(children)
      comboGroups.set(id, children)
    }
  }

  return (
    <div className="space-y-3">
      <AlloPaymentDetail detail={detail} store={store} onChanged={onPayment} />
      {sections.map(items => {
        const first = items[0]
        const combo = first.fixed_combo
        if (!combo) return <FinancialItemRow key={first.id} item={first} />
        return (
          <div className="rounded-[18px] border border-stone-200 p-3" key={combo.group_id}>
            <h3 className="flex justify-between gap-3 px-2 pb-2 text-lg font-bold">
              <span>{combo.group_code} {label({ en: combo.name, zh: combo.name_zh, fr: combo.name_fr })}</span>
              <span>{money(combo.price)}</span>
            </h3>
            <div className="space-y-1">
              {items.map(item => <FinancialItemRow key={item.id} item={item} />)}
            </div>
          </div>
        )
      })}
      {detail.order.order_notes && <p className="whitespace-pre-wrap rounded-xl bg-stone-50 p-3 text-sm">整单备注：{detail.order.order_notes}</p>}
      {detail.order.discount_name && (
        <p className="text-sm font-semibold">
          {detail.order.discount_coupon_id ? 'Coupon' : '折扣'} · {detail.order.discount_name}
          {detail.order_discount_amount != null && ' · −' + money(detail.order_discount_amount)}
        </p>
      )}
    </div>
  )
}
