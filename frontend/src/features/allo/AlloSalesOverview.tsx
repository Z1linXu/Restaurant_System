import { useEffect, useRef, useState } from 'react'
import { useCurrentStore } from '../store/useStoreContext'
import { salesApi, money, signedMoney, type Overview } from './alloSalesService'
import { AlloOrderActions } from './AlloOrderActions'
import { AdjustmentHistory } from './AlloOrderDetails'
import { AlloRecentOrders } from './AlloRecentOrders'
import { AlloCheckout, pendingTarget, type CheckoutTarget } from './AlloCheckout'
import { followReprint, printResultMessage } from '../../services/manualReprintService'
import type { PrintJobRecord } from '../../services/printingAdminService'

const labels = {
  gross: 'Gross Sales / 折扣前销售',
  discount: 'Discounts / 折扣',
  net: 'Net Sales / 税前净销售额',
  tax: 'Taxes / 税',
  total: 'Total Sales incl. Tax / 含税销售额',
  collected: 'Amount Collected / 登记实收',
} as const
const secondary = 'min-h-12 rounded-xl border bg-white px-4 py-3 font-bold disabled:opacity-50'
const primary = 'min-h-12 rounded-xl bg-red-800 px-4 py-3 font-bold text-white disabled:opacity-50'

export function AlloSalesOverview() {
  const { storeId } = useCurrentStore()
  const [showHistory, setShowHistory] = useState(false)
  return showHistory
    ? <AlloRecentOrders key={storeId} store={storeId} onBack={() => setShowHistory(false)} />
    : <DailyOverview key={storeId} store={storeId} onHistory={() => setShowHistory(true)} />
}

function DailyOverview({ store, onHistory }: { store: number; onHistory: () => void }) {
  const [date, setDate] = useState('')
  const [data, setData] = useState<Overview | null>(null)
  const [snapshot, setSnapshot] = useState<Overview | null>(null)
  const [error, setError] = useState('')
  const [status, setStatus] = useState('')
  const [review,setReview] = useState<number | null>(null)
  const [checkout,setCheckout]=useState<CheckoutTarget|null>(null)
  const [busy, setBusy] = useState(false)
  const key = useRef<string | null>(null)
  const inFlight = useRef(false)
  const scope = useRef(0)
  const latest = useRef(0)
  const stop = useRef<(() => void) | null>(null)
  const query = date ? '?date=' + encodeURIComponent(date) : ''

  async function load() {
    const generation = scope.current
    const sequence = ++latest.current
    try {
      const overview = await salesApi<Overview>(store, '/overview' + query)
      if (generation === scope.current && sequence === latest.current) setData(overview)
    } catch (failure) {
      if (generation === scope.current) setError(String(failure))
    }
  }

  useEffect(() => {
    scope.current += 1
    void load()
    const timer = window.setInterval(() => void load(), 30000)
    const refresh = () => void load()
    window.addEventListener('allo-sales-changed', refresh)
    window.addEventListener('focus', refresh)
    return () => {
      scope.current += 1
      window.clearInterval(timer)
      window.removeEventListener('allo-sales-changed', refresh)
      window.removeEventListener('focus', refresh)
      stop.current?.()
    }
  }, [store, date])

  async function run(task: (generation: number) => Promise<void>) {
    if (inFlight.current) return
    inFlight.current = true
    setBusy(true)
    setError('')
    const generation = scope.current
    try {
      await task(generation)
    } catch (failure) {
      if (generation === scope.current) setError(String(failure))
    } finally {
      inFlight.current = false
      if (generation === scope.current) setBusy(false)
    }
  }

  function generate() {
    void run(async generation => {
      const report = await salesApi<Overview>(store, '/reports' + query, {})
      if (generation !== scope.current) return
      stop.current?.()
      setSnapshot(report)
      key.current = crypto.randomUUID()
      setStatus('')
    })
  }

  function print() {
    if (!snapshot?.report_id || !key.current) return
    const request = { report_id: snapshot.report_id, request_key: key.current }
    void run(async generation => {
      const job = await salesApi<PrintJobRecord>(store, '/reports/print', request)
      if (generation !== scope.current) return
      setStatus(printResultMessage(job))
      stop.current?.()
      stop.current = followReprint(job, current => {
        if (generation === scope.current) setStatus(printResultMessage(current))
      })
      key.current = null
    })
  }

  function closePreview() {
    setSnapshot(null)
    key.current = null
    setStatus('')
    setError('')
    stop.current?.()
  }

  const report = snapshot ?? data
  const check = report?.reconciliation
  return (
    <section className="space-y-5 p-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-3xl font-black">Sales Overview / 销售汇总</h1>
        <label className="flex items-center gap-2">营业日期
          <input aria-label="营业日期" type="date" value={date || data?.business_date || ''}
            className="min-h-12 rounded-xl border p-3" disabled={busy} onChange={e => {
              closePreview()
              setDate(e.target.value)
              setData(null)
            }} />
        </label>
        <button className={primary} disabled={busy} onClick={generate}>生成销售汇总预览</button>
        <button className={secondary} disabled={busy} onClick={onHistory}>最近 30 天订单</button>
      </header>
      {error && <p role="alert" className="rounded-xl bg-red-50 p-4">{error}</p>}
      {status && <p role="status">{status}</p>}
      {report && (
        <>
          <div className="grid grid-cols-2 gap-4 lg:grid-cols-3">
            {(Object.keys(labels) as (keyof typeof labels)[]).map(field => (
              <article key={field} className="rounded-2xl bg-white p-5 shadow-sm">
                <p>{labels[field]}</p><strong className="mt-3 block text-3xl">{money(report[field])}</strong>
                {field==='discount' && report.coupon_discount != null && (
                  <p className="mt-2 text-sm">其中 Coupon {money(report.coupon_discount)} · 其他折扣 {money(report.other_discount)}</p>
                )}
              </article>
            ))}
          </div>
          {check && <section className="space-y-3 rounded-2xl bg-white p-5" aria-label="对账结果">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="text-xl font-black">对账结果 · {report.business_date}</h2>
              <strong className={check.difference===0 ? 'text-emerald-800' : 'text-red-800'}>
                {check.difference===0 ? '当日总额相符' : check.difference>0 ? '登记多于应收' : '登记少于应收'}
                {check.difference!==0 && ' '+money(Math.abs(check.difference))}
              </strong>
            </div>
            {check.sale_rounding != null && check.sale_rounding !== report.payments?.cash_rounding &&
              <p>本日销售取整 {signedMoney(check.sale_rounding)} · 依订单日期计算</p>}
            <p>当日应收净额 {money(check.expected)}　登记实收 {money(report.collected)}</p>
            {(report.payments?.legacy_count ?? 0)>0 && <p>旧单未记录收款方式，已从当日应收净额中剔除。</p>}
            {check.transfers.length>0 && <div className="rounded-xl bg-stone-50 p-3">
              <h3 className="font-bold">跨日收款及退款 · 已计入对应日期</h3>
              {check.transfers.map(row => (
                <button key={row.id+'-'+row.event_date} disabled={!!snapshot} onClick={()=>setReview(row.id)}
                  className="block min-h-12 text-left font-semibold">
                  {row.sale_date} {row.table_no || row.pickup_no || '#'+row.id} · {row.event_date}
                  {row.amount < 0 ? ' 退款 ' : ' 收款 '}{money(Math.abs(row.amount))}
                </button>))}
            </div>}
            <h3 className="font-bold">待核对订单 · {check.open.length} 单</h3>
            <div className="grid gap-2 md:grid-cols-2">
              {check.open.map(row => (
                <button key={row.id} disabled={!!snapshot} className="min-h-14 rounded-xl border border-amber-300 bg-amber-50 p-3 text-left"
                  onClick={()=>row.method ? setReview(row.id) : setCheckout(pendingTarget({...row,total_amount:row.due}))}>
                  <strong>{row.table_no || row.pickup_no || '#'+row.id} · {row.sale_date} {row.submitted_at.slice(11,16)}</strong>
                  <span className="ml-2">{row.status==='cancelled' ? '已作废' : ''}</span>
                  <span className="block font-semibold text-red-900">
                    {!row.method ? '待登记' : row.received>row.due ? '核对退款' : '待补收'} {money(Math.abs(row.received-row.due))}
                  </span>
                  {row.method && <span>应收 {money(row.due)} · 登记 {money(row.received)}</span>}
                </button>))}
            </div>
            {!!check.open.length && <p className="text-sm text-stone-600">按订单日期列出。往日未处理的订单不重复计入今天应收。</p>}
          </section>}
          <p>{report.collected_note} 已扣除下列退款。</p>
          {report.payments && <div className="space-y-2 rounded-2xl bg-white p-5">
            <h2 className="text-xl font-black">Payment Summary / 收款汇总</h2>
            <p>Card / 刷卡 · {report.payments.card_count} 单 · {money(report.payments.card_amount)}</p>
            <p>Cash / 现金 · {report.payments.cash_count} 单 · {money(report.payments.cash_amount)}</p>
            {report.payments.cash_rounding != null && <p>现金取整 {signedMoney(report.payments.cash_rounding)} · 已计入现金实收</p>}
            {!!report.payments.card_refund_count && <p>其中刷卡退款 · {report.payments.card_refund_count} 笔 · {money(report.payments.card_refunded ?? 0)}</p>}
            {!!report.payments.cash_refund_count && <p>其中现金退款 · {report.payments.cash_refund_count} 笔 · {money(report.payments.cash_refunded ?? 0)}</p>}
            {report.coupon_discount == null && <p>Coupon / 优惠 · {report.payments.coupon_count} 单 · {money(report.payments.coupon_amount)}</p>}
            <p>零元结清 · {report.payments.zero_count} 单</p>
            <p>待登记 · {report.payments.pending.length} 单 · {money(report.payments.pending_amount)}</p>
            {!snapshot && !check && report.payments.pending.map(row=><button key={row.id} className={secondary} onClick={()=>setCheckout(pendingTarget(row))}>
              {pendingTarget(row).label} · {money(row.total_amount)} · 收款</button>)}
            {report.payments.legacy_count>0 && <p>历史未记录收款方式 · {report.payments.legacy_count} 单 · {money(report.payments.legacy_amount)}</p>}
          </div>}
          <p>{report.business_date}</p>
          <div className="flex flex-wrap gap-5 rounded-2xl bg-white p-5">
            <p>Dine-in / 堂食：{report.dine_in.count} 单 · {money(report.dine_in.total)}</p>
            <p>Takeout / 外带：{report.takeout.count} 单 · {money(report.takeout.total)}</p>
            <p>有效订单 {report.order_count} · 整单作废 {report.voided_orders} · 作废菜品 {report.voided_quantity} 份
              {report.voided_addon_quantity > 0 && ` · 单独作废加料 ${report.voided_addon_quantity} 份`} · 作废税前金额 {money(report.voided_gross)}</p>
          </div>
          <h2 className="text-xl font-bold">作废与折扣明细</h2>
          {report.adjustments.length > 0 ? <AdjustmentHistory rows={report.adjustments} /> : <p>暂无调整记录。</p>}
          {snapshot && (
            <div className="rounded-2xl bg-white p-5">
              <div className="mb-4 flex flex-wrap gap-3">
                <button disabled={busy || !key.current} className={primary} onClick={print}>打印此报告</button>
                <button disabled={busy} className={secondary} onClick={closePreview}>返回实时汇总</button>
              </div>
              <pre className="overflow-x-auto whitespace-pre-wrap font-mono text-base">{snapshot.rendered_text}</pre>
            </div>
          )}
        </>
      )}
      {review!=null && <AlloOrderActions key={review} store={store} id={review}
        onClose={()=>{setReview(null);void load()}} onChanged={()=>void load()} />}
      {checkout && <AlloCheckout key={checkout.id} store={store} target={checkout} onClose={()=>setCheckout(null)} onPaid={()=>{setCheckout(null);void load()}}/>}
    </section>
  )
}
