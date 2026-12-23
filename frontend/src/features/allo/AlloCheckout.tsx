import { useEffect, useRef, useState } from 'react'
import { useLocale } from '../../i18n/useLocale'
import { money, signedMoney, notifySalesChanged, salesApi, type CheckoutRequest, type FinancialDetail, type Outstanding, type Preset, type Tender } from './alloSalesService'

const button = 'min-h-12 rounded-2xl border bg-white px-4 py-3 font-bold disabled:opacity-50'
const primary = 'min-h-14 rounded-2xl bg-[var(--primary)] px-5 py-3 font-bold text-white disabled:opacity-50'
export type CheckoutTarget = {id: number; label: string; pickup: boolean}
type Choice = Pick<CheckoutRequest, 'coupon' | 'remove_coupon'>
type Quote = {total: number; cash_total?: number; tax: number; order_discount: number; discount_name: string | null}

export function pendingTarget(order: Outstanding): CheckoutTarget {
  return {id: order.id, label: order.pickup_no || order.table_no || '#' + order.id, pickup: order.order_type !== 'dine_in'}
}

export function PendingTakeouts({store, onSelect}: {store: number; onSelect: (target: CheckoutTarget) => void}) {
  const {label} = useLocale()
  const [rows, setRows] = useState<Outstanding[]>([])
  const [error, setError] = useState(false)
  useEffect(() => {
    let disposed = false, sequence = 0
    const load = async () => {
      const current = ++sequence
      try {
        const data = await salesApi<Outstanding[]>(store, '/pending-takeouts')
        if (!disposed && sequence === current) { setRows(data); setError(false) }
      } catch { if (!disposed && sequence === current) setError(true) }
    }
    void load()
    const timer = window.setInterval(load, 15000)
    window.addEventListener('focus', load)
    window.addEventListener('allo-sales-changed', load)
    return () => { disposed = true; window.clearInterval(timer); window.removeEventListener('focus', load); window.removeEventListener('allo-sales-changed', load) }
  }, [store])
  return <section aria-label={label({zh:'待收外带', en:'Unpaid takeout', fr:'À emporter à encaisser'})} className="rounded-2xl bg-white p-3">
    <div className="flex flex-wrap items-center gap-3"><h2 className="font-black">{label({zh:'待收外带', en:'Unpaid takeout', fr:'À emporter à encaisser'})} · {rows.length}</h2>
      {error && <button className={button} onClick={notifySalesChanged}>{label({zh:'刷新待收外带',en:'Refresh pickups',fr:'Actualiser les commandes'})}</button>}
      {rows.map(row => <button key={row.id} className={button} onClick={() => onSelect(pendingTarget(row))}>
        {pendingTarget(row).label} · {money(row.total_amount)}
      </button>)}
    </div>
  </section>
}

export function AlloCheckout({store, target, onClose, onPaid}: {
  store: number; target: CheckoutTarget; onClose: () => void; onPaid: (detail: FinancialDetail) => void
}) {
  const {label} = useLocale()
  const [detail, setDetail] = useState<FinancialDetail | null>(null)
  const [quote, setQuote] = useState<Quote | null>(null)
  const [choice,setChoice] = useState<Choice>({})
  const [coupons,setCoupons] = useState<Preset[]>([])
  const [showCoupons,setShowCoupons] = useState(false)
  const [error,setError] = useState('')
  const [busy,setBusy] = useState(false)
  const [again,setAgain] = useState(0)
  const updating = useRef(false)
  const retry = useRef<CheckoutRequest | null>(null)
  const alive = useRef(false)
  const onSuccess = useRef(onPaid)
  onSuccess.current = onPaid
  const base = '/orders/' + target.id
  const receiptName = detail?.order.discount_coupon_id ? detail.order.discount_name : null
  const selectedName = choice.coupon ? quote?.discount_name : choice.remove_coupon ? null : receiptName

  const showError = (e: unknown) => setError(e instanceof Error ? e.message : String(e))
  function requestFor(data: FinancialDetail, method: Tender, total: number, coupon: Choice): CheckoutRequest {
    return {action:'SETTLE', method, expected_total:total, expected_revision:data.order.current_revision ?? 0,
      payment_version:data.payment?.version ?? 0, request_key:crypto.randomUUID(), ...coupon}
  }
  async function send(request: CheckoutRequest) {
    retry.current = request
    const result = await salesApi<FinancialDetail>(store,base+'/checkout',request)
    if (!alive.current) return
    retry.current = null
    notifySalesChanged()
    onSuccess.current(result)
  }
  async function run(task: () => Promise<void>) {
    if (updating.current) return
    updating.current = true; setBusy(true); setError('')
    try { await task() }
    catch (e) { if (alive.current) showError(e) }
    finally { updating.current = false; if (alive.current) setBusy(false) }
  }
  useEffect(() => {
    alive.current = true
    let current = true
    setDetail(null); setQuote(null); setError(''); setChoice({}); setShowCoupons(false)
    Promise.all([salesApi<FinancialDetail>(store,base),salesApi<Preset[]>(store,'/coupons')]).then(([data, presets]) => {
      if (!current) return
      if (data.payment?.method) { notifySalesChanged(); onSuccess.current(data); return }
      retry.current = null
      setDetail(data); setQuote({total:data.amounts.total,cash_total:data.cash_total,tax:data.amounts.tax,order_discount:data.order_discount_amount ?? 0,discount_name:data.order.discount_name})
      setCoupons(presets.filter(p=>p.enabled))
      if (data.amounts.total === 0) void run(() => send(requestFor(data,'ZERO',0,{})))
    }).catch(e=>{if(current) showError(e)})
    return () => { current=false; alive.current=false }
  },[store,base,again])

  function choose(next: Choice) {
    if (!detail) return
    void run(async () => {
      const value = await salesApi<Quote>(store,base+'/checkout/preview',{action:'SETTLE',expected_revision:detail.order.current_revision,...next})
      if (!alive.current) return
      setChoice(next); setQuote(value); setShowCoupons(false)
      if (value.total === 0) await send(requestFor(detail,'ZERO',0,next))
    })
  }
  const locked = busy || !!retry.current
  return <div className="fixed inset-0 z-[100] grid place-items-center bg-black/45 p-3">
    <section role="dialog" aria-modal="true" aria-label={label({zh:'结账',en:'Checkout',fr:'Encaisser'})}
      className="max-h-[94dvh] w-full max-w-lg overflow-auto rounded-3xl bg-white p-5 shadow-xl">
      <header className="flex items-center justify-between gap-3">
        <h2 className="text-2xl font-black">{target.label} · {label({zh:'结账',en:'Checkout',fr:'Encaisser'})}</h2>
        <button className={button} disabled={busy} onClick={onClose}>{target.pickup
          ? label({zh:'取餐时收款',en:'Pay at pickup',fr:'Payer au retrait'})
          : label({zh:'返回',en:'Back',fr:'Retour'})}</button>
      </header>
      {quote && <div className="my-4 space-y-2">
        <div className="flex justify-between text-stone-700"><span>{label({zh:'税费',en:'Tax',fr:'Taxes'})}</span>{money(quote.tax)}</div>
        {quote.discount_name && <div className="flex justify-between text-red-900"><span>{quote.discount_name}</span>−{money(quote.order_discount)}</div>}
        <div className="flex justify-between border-t pt-3 text-2xl font-black"><span>{label({zh:'含税应收',en:'Total due',fr:'Total à payer'})}</span>{money(quote.total)}</div>
        {quote.cash_total != null && quote.cash_total !== quote.total && (
          <div className="flex justify-between text-stone-700">
            <span>{label({zh:'现金取整',en:'Cash rounding',fr:'Arrondi en espèces'})}</span>
            <span>{signedMoney(quote.cash_total - quote.total)}</span>
          </div>
        )}
      </div>}
      {error && <div role="alert" className="my-3 space-y-2 text-red-900"><p>{error}</p>
        {retry.current && <button className={button} disabled={busy} onClick={()=>void run(()=>send(retry.current!))}>{label({zh:'重试本次登记',en:'Retry this payment',fr:'Réessayer cet encaissement'})}</button>}
        <button className={button} disabled={busy} onClick={()=>setAgain(v=>v+1)}>{label({zh:'查看最新订单',en:'Refresh order',fr:'Actualiser la commande'})}</button>
      </div>}
      {detail && quote && <div className="space-y-3">
        <button className={button+' w-full'} disabled={locked} aria-expanded={showCoupons} onClick={()=>setShowCoupons(!showCoupons)}>
          Coupon{selectedName ? ' · '+selectedName : ''}
        </button>
        {showCoupons && <div className="flex flex-wrap gap-2">{coupons.map(p=>
          <button key={p.id} className={button} disabled={locked} onClick={()=>choose({coupon:{id:p.id,revision:p.revision}})}>{p.name} · {p.discount_type==='PERCENT'?p.value+'%':money(p.value)}</button>)}
          {selectedName && <button className={button} disabled={locked} onClick={()=>choose(receiptName?{remove_coupon:true}:{})}>{label({zh:'移除优惠券',en:'Remove coupon',fr:'Retirer le coupon'})}</button>}
          {!coupons.length && !selectedName && <p>{label({zh:'暂无可用优惠券',en:'No available coupons',fr:'Aucun coupon disponible'})}</p>}
        </div>}
        {quote.total>0 && <div className="grid grid-cols-2 gap-2">{(['CARD','CASH'] as const).map(method=><button key={method} disabled={locked}
          className={method==='CARD'?primary:button} onClick={()=>void run(()=>send(requestFor(detail,method,quote.total,choice)))}>
          {method==='CARD'?label({zh:'刷卡已收',en:'Paid by card',fr:'Payé par carte'}):label({zh:'现金已收',en:'Paid in cash',fr:'Payé comptant'})}
          <span className="block text-xl tabular-nums">{money(method==='CASH' ? quote.cash_total ?? quote.total : quote.total)}</span>
        </button>)}</div>}
      </div>}
      {(!detail&&!error || busy) && <p role="status" className="mt-3">{label({zh:'处理中…',en:'Processing…',fr:'Traitement…'})}</p>}
    </section>
  </div>
}
