import { useEffect, useState } from 'react'
import { Button } from '../../../components/ui/Button'
import { Card } from '../../../components/ui/Card'
import { buildDefaultDraft } from '../../../hooks/useOrderSessions'
import { buildFixedComboLine, buildLocalLineItem } from '../../../hooks/useDraftOrder'
import { useLocale } from '../../../i18n/useLocale'
import type { FixedCombo, FixedComboGroup, FixedComboGroupCode } from '../../../services/alloFixedComboService'
import type { FixedComboComponent, ItemCustomizationDraft, MenuItem, OrderLineItem } from '../../../types/ordering'
import { withMenuCode } from '../../../utils/menuCode'
import { calculateDraftLineSubtotal } from '../../../utils/orderPricing'
import { templateSelectionError } from '../../../utils/templateCustomization'
import { isBogoItem, isQuickAddItem } from '../orderingCustomizationRules'
import { ItemCustomizationModal } from './ItemCustomizationModal'

export function allowsComboItem(group: FixedComboGroup, item: MenuItem) {
  return item.isActive !== false
    && !item.soldOut
    && isBogoItem(item)
    && (group.category_ids.includes(Number(item.categoryId)) || group.item_ids.includes(Number(item.id)))
}

interface Props {
  combo: FixedCombo
  items: MenuItem[]
  initialComponents?: FixedComboComponent[]
  editing?: boolean
  disabled?: boolean
  allowBogo: boolean
  onClose: () => void
  onSave: (line: OrderLineItem) => void
}

interface CustomizingComponent {
  item: MenuItem
  groupCode: FixedComboGroupCode
  draft: ItemCustomizationDraft
  componentId?: string
}

export function FixedComboModal({ combo, items, initialComponents = [], editing, disabled, allowBogo, onClose, onSave }: Props) {
  const { t, label } = useLocale()
  const [components, setComponents] = useState(initialComponents)
  const [activeCode, setActiveCode] = useState(combo.groups[0]?.group_code)
  const [customization, setCustomization] = useState<CustomizingComponent | null>(null)
  const activeGroup = combo.groups.find((group) => group.group_code === activeCode) ?? combo.groups[0]
  const name = label({ en: combo.name, zh: combo.name_zh, fr: combo.name_fr })
  const lineName = (line: OrderLineItem) => withMenuCode(line.skuSnapshot, label({ en: line.nameEn, zh: line.nameZh, fr: line.nameFr }))
  const unavailableGroups = components.filter((entry) => !combo.groups.some((group) => group.group_code === entry.groupCode))
  const activeComponents = components.filter((entry) => entry.groupCode === activeGroup?.group_code)
  const options = activeGroup ? items.filter((item) => allowsComboItem(activeGroup, item)) : []
  const canChoose = !disabled && activeGroup && activeComponents.length < activeGroup.quantity

  const count = (code: FixedComboGroupCode) => components.filter((entry) => entry.groupCode === code).length
  const matchesCurrentConfig = ({ groupCode, line }: FixedComboComponent) => {
    const group = combo.groups.find((candidate) => candidate.group_code === groupCode)
    const item = items.find((candidate) => candidate.id === line.menuItemId)
    return Boolean(group && item && allowsComboItem(group, item) && !templateSelectionError(item, line.selection))
  }
  const complete = combo.groups.length > 0 && combo.groups.every((group) => count(group.group_code) === group.quantity)
    && components.every(matchesCurrentConfig)
  const configuredLine = buildFixedComboLine(combo, components)

  useEffect(() => {
    if (customization) return
    const originalOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    return () => { document.body.style.overflow = originalOverflow }
  }, [customization])

  function addComponent(item: MenuItem) {
    if (!canChoose || !activeGroup) return
    const draft = buildDefaultDraft(item)
    if (isQuickAddItem(item, true)) {
      const component = { groupCode: activeGroup.group_code, line: buildLocalLineItem(item, draft, true) }
      setComponents((current) => [...current, component])
      return
    }
    setCustomization({ item, draft, groupCode: activeGroup.group_code })
  }

  if (customization) return (
    <ItemCustomizationModal
      item={customization.item}
      draft={customization.draft}
      mode={customization.componentId ? 'edit' : 'add'}
      allowRiceNotes
      comboComponent
      allowBogo={allowBogo && isBogoItem(customization.item)}
      subtotal={calculateDraftLineSubtotal(customization.item, customization.draft, true)}
      onClose={() => setCustomization(null)}
      onChange={(draft) => setCustomization((previous) => previous ? { ...previous, draft } : null)}
      submitDisabled={disabled}
      onSubmit={() => {
        if (disabled) return
        const line = buildLocalLineItem(customization.item, customization.draft, true)
        setComponents((current) => customization.componentId
          ? current.map((entry) => entry.line.id === customization.componentId
              ? { ...entry, line: { ...line, id: entry.line.id } }
              : entry)
          : [...current, { groupCode: customization.groupCode, line }])
        setCustomization(null)
      }}
    />
  )

  return (
    <div className="fixed inset-0 z-40 flex items-center justify-center bg-[rgba(26,28,25,0.18)] p-3 backdrop-blur-sm md:p-6"
      onPointerDown={(event) => { if (event.target === event.currentTarget) onClose() }}>
      <Card role="dialog" aria-modal="true" aria-label={name} className="flex max-h-[93dvh] w-full max-w-5xl flex-col overflow-hidden p-0">
        <header className="flex items-center justify-between gap-4 border-b px-5 py-4">
          <div>
            <h2 className="text-2xl font-extrabold md:text-3xl">{name}</h2>
            <p className="font-bold text-[var(--primary)]">{t('mealCombo.fixedPrice')} ${Number(combo.price).toFixed(2)}</p>
          </div>
          <Button variant="secondary" className="min-h-12" onClick={onClose}>{t('common.close')}</Button>
        </header>
        <nav aria-label={t('mealCombo.title')} className="grid grid-cols-2 gap-2 px-5 py-3 md:grid-cols-4">
          {combo.groups.map((group) => (
            <button key={group.group_code} type="button" aria-pressed={activeGroup?.group_code === group.group_code}
              onClick={() => setActiveCode(group.group_code)}
              className={`flex min-h-12 items-center justify-between gap-2 rounded-xl px-3 font-bold ${activeGroup?.group_code === group.group_code ? 'bg-[var(--primary)] text-white' : 'bg-[var(--surface-container-low)]'}`}>
              {t(`mealCombo.${group.group_code}`)}
              <span className="tabular-nums">{count(group.group_code)}/{group.quantity}</span>
            </button>
          ))}
        </nav>
        <section className="min-h-0 flex-1 space-y-4 overflow-y-auto overscroll-contain px-5 pb-4">
          {unavailableGroups.map((entry) => (
            <div key={entry.line.id} className="flex items-center justify-between gap-3 rounded-xl bg-red-50 p-3">
              <div>
                <p className="font-bold">{lineName(entry.line)}</p>
                <p className="text-sm text-[var(--primary)]">{t('mealCombo.unavailable')}</p>
              </div>
              <Button variant="secondary" className="min-h-11" disabled={disabled} onClick={() => setComponents(
                (current) => current.filter((option) => option.line.id !== entry.line.id),
              )}>{t('common.remove')}</Button>
            </div>
          ))}
          {activeComponents.length > 0 ? (
            <ul className="space-y-2">
              {activeComponents.map((entry) => {
                const item = options.find((candidate) => candidate.id === entry.line.menuItemId)
                return (
                  <li key={entry.line.id} className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-[var(--surface-container-low)] p-3">
                    <div className="min-w-0">
                      <p className="font-bold">{lineName(entry.line)}{entry.line.lineSubtotal > 0 ? ` · +$${entry.line.lineSubtotal.toFixed(2)}` : ''}</p>
                      {entry.line.selection.bogo ? <p className="text-sm font-semibold text-[var(--primary)]">{t('promotion.bogo')}</p> : null}
                      {entry.line.summaryTags.length > 0 ? <p className="text-sm text-[var(--muted)]">{entry.line.summaryTags.map(label).join(' · ')}</p> : null}
                      {!matchesCurrentConfig(entry) ? <p className="text-sm text-[var(--primary)]">{t('mealCombo.unavailable')}</p> : null}
                    </div>
                    <div className="flex gap-2">
                      {item ? <Button variant="secondary" className="min-h-11" disabled={disabled} onClick={() => setCustomization({
                        item, groupCode: entry.groupCode, draft: { ...entry.line.selection, quantity: 1 }, componentId: entry.line.id,
                      })}>{t('common.edit')}</Button> : null}
                      <Button variant="secondary" className="min-h-11" disabled={disabled} onClick={() => setComponents(
                        (current) => current.filter((option) => option.line.id !== entry.line.id),
                      )}>{t('common.remove')}</Button>
                    </div>
                  </li>
                )
              })}
            </ul>
          ) : null}
          {canChoose ? (
            <div className="grid grid-cols-2 gap-2 md:grid-cols-3">
              {options.map((item) => (
                <button key={item.id} type="button" onClick={() => addComponent(item)}
                  className="min-h-14 rounded-xl border bg-white p-3 text-left font-semibold hover:border-[var(--primary)]">
                  {withMenuCode(item.sku, label({ en: item.nameEn, zh: item.nameZh, fr: item.nameFr }))}
                </button>
              ))}
              {!options.length ? <p className="col-span-full text-[var(--muted)]">{t('mealCombo.noChoices')}</p> : null}
            </div>
          ) : null}
        </section>
        <footer className="flex items-center justify-between gap-3 border-t px-5 py-4">
          <div className="text-xl font-extrabold tabular-nums text-[var(--on-surface)]">${configuredLine.lineSubtotal.toFixed(2)}</div>
          <Button className="min-h-12" disabled={disabled || !complete} onClick={() => onSave(configuredLine)}>
            {t(editing ? 'mealCombo.update' : 'mealCombo.add')}
          </Button>
        </footer>
      </Card>
    </div>
  )
}
