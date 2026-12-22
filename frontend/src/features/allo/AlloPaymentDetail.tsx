import {useLayoutEffect, useRef, useState} from 'react'
import {reprintOrderReceipt} from '../../services/orderService'
import {followReprint,printResultMessage,reprintErrorMessage} from '../../services/manualReprintService'
import {useLocale} from '../../i18n/useLocale'
import {money,signedMoney,notifySalesChanged,salesApi,type CheckoutRequest,type FinancialDetail,type Tender} from './alloSalesService'

export function AlloPaymentDetail({detail,store,onChanged}: {detail:FinancialDetail;store?:number;onChanged?:(d:FinancialDetail)=>void}) {
  const {label,locale}=useLocale()
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const [printStatus,setPrintStatus]=useState('')
  const stop=useRef<(() => void) | null>(null)
  const inFlight=useRef(false)
  const scope=useRef(0)
  const intent=useRef<CheckoutRequest|null>(null)
  useLayoutEffect(() => {
    intent.current=null
    inFlight.current=false
    setBusy(false)
    setError('')
    setPrintStatus('')
    return () => { scope.current++; stop.current?.() }
  },[store,detail.order.id])
  const payment=detail.payment
  if (!payment) return null
  const word=(zh:string,en:string,fr:string)=>label({zh,en,fr})
  const name=(method:Tender)=>method==='CARD'?word('刷卡','Card','Carte'):method==='CASH'?word('现金','Cash','Comptant'):word('零元结清','Zero balance','Solde nul')
  if (!payment.method) return <p>{word('收款待登记','Payment pending','Paiement en attente')}</p>
  const difference=Math.round(((detail.payment_due ?? detail.amounts.total)-payment.received)*100)/100
  const time=(date:string)=>new Date(date).toLocaleString(locale,{timeZone:'America/Toronto'})
  async function change(action:'CORRECT'|'BALANCE',method:Tender) {
    if (!store || !onChanged || inFlight.current || !payment) return
    const activeScope=scope.current
    inFlight.current=true;setBusy(true);setError('')
    const body:CheckoutRequest={request_key:crypto.randomUUID(),expected_revision:detail.order.current_revision??0,payment_version:payment.version,expected_total:detail.amounts.total,action,method}
    if (intent.current && intent.current.action===action && intent.current.method===method && intent.current.payment_version===payment.version && intent.current.expected_revision===body.expected_revision)
      body.request_key=intent.current.request_key
    intent.current=body
    try {
      const result=await salesApi<FinancialDetail>(store,'/orders/'+detail.order.id+'/checkout',body)
      notifySalesChanged()
      if(scope.current!==activeScope || result.order.id!==detail.order.id || result.order.store_id!==store) return
      intent.current=null;onChanged(result)
    } catch(e) {if(scope.current===activeScope) setError(String(e))}
    finally {if(scope.current===activeScope){inFlight.current=false;setBusy(false)}}
  }
  async function printFinal() {
    if (inFlight.current || !store || detail.order.store_id!==store) return
    const generation=scope.current
    inFlight.current=true;setBusy(true);setPrintStatus('')
    stop.current?.()
    try {
      const job=await reprintOrderReceipt(detail.order.id,'FRONTDESK_RECEIPT')
      if (scope.current!==generation) return
      setPrintStatus(printResultMessage(job))
      stop.current=followReprint(job, current=>{
        if(scope.current===generation) setPrintStatus(printResultMessage(current))
      })
    } catch(e) { if(scope.current===generation) setPrintStatus(reprintErrorMessage(e)) }
    finally {if(scope.current===generation){inFlight.current=false;setBusy(false)}}
  }
  const editable=!!store&&!!onChanged
  const other=payment.method==='CARD'?'CASH':'CARD'
  const style='min-h-11 rounded-xl border bg-white px-3 font-bold disabled:opacity-50'
  return <section className="space-y-2 rounded-2xl bg-stone-50 p-4">
    <h3 className="text-lg font-black">{name(payment.method)} · {money(payment.received)}</h3>
    {payment.method==='CASH' && payment.cash_rounding != null && (
      <p>{word('现金取整','Cash rounding','Arrondi en espèces')} {signedMoney(payment.cash_rounding)}</p>
    )}
    <p>{payment.paid_at && time(payment.paid_at)} · {payment.actor_name}</p>
    {editable && detail.order.status==='completed' && difference===0 &&
      <button type="button" className={style} disabled={busy} onClick={()=>void printFinal()}>
        {word('打印结算小票','Print final receipt','Imprimer le reçu final')}
      </button>}
    {printStatus && <p role="status">{printStatus}</p>}
    {editable && detail.can_correct_payment && payment.method!=='ZERO' && <button className={style} disabled={busy}
      onClick={()=>void change('CORRECT',other)}>{word('更正为','Correct to','Corriger pour')} {name(other)}</button>}
    {difference!==0 && <div><p>{difference<0?word('待退款','Refund due','À rembourser'):word('待补收','Balance due','À percevoir')} {money(Math.abs(difference))}</p>
      {editable && (payment.method==='ZERO'?['CARD','CASH'] as const:[payment.method]).map(method=><button className={style} disabled={busy} key={method}
        onClick={()=>void change('BALANCE',method)}>{name(method)} · {difference<0?word('已实际退款','Refund given','Remboursement effectué'):word('已收到差额','Balance received','Solde perçu')}
          {' '}{money(payment.method==='ZERO' && method==='CASH' ? detail.cash_total ?? Math.abs(difference) : Math.abs(difference))}
        </button>)}
    </div>}
    {!!detail.payment_history && detail.payment_history.length>1 && <details><summary>{word('收款记录','Payment history','Historique des paiements')}</summary>
      {detail.payment_history.map((e,i)=><p key={i}>{time(e.recorded_at)} · {e.actor_name} · {e.action==='AMEND' ? word('折扣同步更正','Discount correction','Correction de remise') : e.action==='CORRECT' ? word('更换方式','Tender change','Changement de mode') : e.action==='BALANCE' ? word('实际收退','Payment adjustment','Ajustement') : word('登记','Settled','Enregistré')} · {name(e.method)} · Card {money(e.card_delta)} / Cash {money(e.cash_delta)}</p>)}
    </details>}
    {error && <p role="alert">{error}</p>}
  </section>
}
