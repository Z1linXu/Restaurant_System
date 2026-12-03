import { useEffect, useState } from 'react'
import { Button } from '../../components/ui/Button'
import { Card } from '../../components/ui/Card'
import { useLocale } from '../../i18n/useLocale'
import { ApiRequestError, getApiUserMessage } from '../../services/apiClient'
import {
  fetchFixedCombos,
  fixedComboGroupCodes,
  saveFixedCombo,
  type FixedCombo,
  type FixedComboConfig,
  type FixedComboGroup,
} from '../../services/alloFixedComboService'
import type { MenuItemAdminRecord } from '../../services/platformAdminService'
import { withMenuCode } from '../../utils/menuCode'

interface Props {
  storeId: number
  categories: { id: number; label: string }[]
  menuItems: MenuItemAdminRecord[]
}

interface Editor extends FixedComboConfig {
  id?: number
  revision?: number
}

const inputClass = 'min-h-11 w-full rounded-xl border border-black/15 bg-white px-3 py-2 font-medium'
const blankGroup = (code: FixedComboGroup['group_code']): FixedComboGroup =>
  ({ group_code: code, quantity: 0, category_ids: [], item_ids: [] })

function sorted(combos: FixedCombo[]) {
  return [...combos].sort((left, right) => left.sort_order - right.sort_order || left.id - right.id)
}

export function FixedComboManagementPanel({ storeId, categories, menuItems }: Props) {
  const { t, label } = useLocale()
  const [combos, setCombos] = useState<FixedCombo[]>([])
  const [editor, setEditor] = useState<Editor | null>(null)
  const [loaded, setLoaded] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    fetchFixedCombos(storeId, true, controller.signal).then((result) => {
      if (controller.signal.aborted) return
      setCombos(sorted(result))
      setLoaded(true)
      setError('')
    }).catch((failure) => {
      if (!controller.signal.aborted) setError(getApiUserMessage(failure, t('promotion.unavailable')))
    })
    return () => controller.abort()
  }, [storeId, t])

  function changeGroup(group: FixedComboGroup) {
    setEditor((previous) => previous
      ? { ...previous, groups: [...previous.groups.filter((candidate) => candidate.group_code !== group.group_code), group] }
      : null)
  }

  async function save() {
    if (!editor || saving) return
    const groups = fixedComboGroupCodes.map((code) => editor.groups.find((candidate) => candidate.group_code === code))
      .filter((group): group is FixedComboGroup => Boolean(group && group.quantity > 0))
    if (!groups.length || groups.some((group) => group.category_ids.length === 0 && group.item_ids.length === 0)) {
      setError(t('mealCombo.noGroups'))
      return
    }

    setSaving(true)
    setError('')
    try {
      const saved = await saveFixedCombo(storeId, { ...editor, groups })
      setCombos((current) => sorted([...current.filter((combo) => combo.id !== saved.id), saved]))
      setEditor(null)
    } catch (failure) {
      setError(getApiUserMessage(failure, t('promotion.unavailable')))
      if (failure instanceof ApiRequestError && failure.code === 'FIXED_COMBO_CHANGED') {
        await fetchFixedCombos(storeId, true).then((next) => setCombos(sorted(next))).catch(() => undefined)
      }
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card className="space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-xl font-extrabold">{t('mealCombo.manage')}</h2>
        <Button disabled={!loaded || saving} onClick={() => {
          setError('')
          setEditor({
            name: '', name_zh: '', name_fr: '', price: 0, enabled: true, sort_order: (combos.at(-1)?.sort_order ?? 0) + 10,
            groups: [],
          })
        }}>{t('mealCombo.addNew')}</Button>
      </div>
      {error ? <p role="alert" className="rounded-xl bg-red-50 p-3 font-semibold text-[var(--primary)]">{error}</p> : null}
      {!loaded && !error ? <p className="text-[var(--muted)]">{t('common.loading')}</p> : null}
      {!editor ? (
        <ul className="space-y-2">
          {combos.map((combo) => (
            <li key={combo.id} className="flex items-center justify-between gap-3 rounded-xl bg-[var(--surface-container-low)] p-3">
              <div>
                <p className="font-bold">{label({ en: combo.name, zh: combo.name_zh, fr: combo.name_fr })} · ${Number(combo.price).toFixed(2)}</p>
                <p className="text-sm text-[var(--muted)]">
                  {t(combo.enabled ? 'common.enabled' : 'common.disabled')} · {combo.groups.map((group) => `${group.quantity} × ${t(`mealCombo.${group.group_code}`)}`).join(' · ')}
                </p>
              </div>
              <Button variant="secondary" onClick={() => { setError(''); setEditor({ ...combo, price: Number(combo.price) }) }}>{t('common.edit')}</Button>
            </li>
          ))}
        </ul>
      ) : (
        <form className="space-y-4" onSubmit={(event) => { event.preventDefault(); void save() }}>
          <fieldset disabled={saving} className="space-y-4">
            <div className="grid gap-3 md:grid-cols-3">
              <label className="space-y-1 text-sm font-semibold">English
                <input className={inputClass} required maxLength={120} value={editor.name} onChange={(event) => setEditor({ ...editor, name: event.target.value })} />
              </label>
              <label className="space-y-1 text-sm font-semibold">简体中文
                <input className={inputClass} maxLength={120} value={editor.name_zh ?? ''} onChange={(event) => setEditor({ ...editor, name_zh: event.target.value })} />
              </label>
              <label className="space-y-1 text-sm font-semibold">Français
                <input className={inputClass} maxLength={120} value={editor.name_fr ?? ''} onChange={(event) => setEditor({ ...editor, name_fr: event.target.value })} />
              </label>
              <label className="space-y-1 text-sm font-semibold">{t('mealCombo.fixedPrice')}
                <input className={inputClass} type="number" min={0} step={0.01} required value={editor.price} onChange={(event) => setEditor({ ...editor, price: Number(event.target.value) })} />
              </label>
              <label className="space-y-1 text-sm font-semibold">{t('mealCombo.sortOrder')}
                <input className={inputClass} type="number" min={0} step={1} required value={editor.sort_order} onChange={(event) => setEditor({ ...editor, sort_order: Number(event.target.value) })} />
              </label>
              <label className="flex items-center gap-3 text-sm font-semibold">
                <input type="checkbox" checked={editor.enabled} onChange={(event) => setEditor({ ...editor, enabled: event.target.checked })} />
                {t('common.enabled')}
              </label>
            </div>
            {fixedComboGroupCodes.map((code) => {
              const group = editor.groups.find((candidate) => candidate.group_code === code) ?? blankGroup(code)
              const itemLabel = (item: MenuItemAdminRecord) => withMenuCode(item.sku, label({ en: item.name_en, zh: item.name_zh, fr: item.name_fr }))
              const availableItems = menuItems.filter((item) => item.id != null && !['ADDON', 'ADD_ON'].includes(item.item_type.toUpperCase()) && categories.some((category) => category.id === item.category_id))
              const toggle = (key: 'category_ids' | 'item_ids', id: number) => changeGroup({
                ...group,
                [key]: group[key].includes(id) ? group[key].filter((existing) => existing !== id) : [...group[key], id],
              })
              return (
                <details key={code} className="rounded-xl border border-black/10 bg-[var(--surface-container-low)] p-3">
                  <summary className="min-h-10 cursor-pointer py-2 font-bold">{t(`mealCombo.${code}`)} · {group.quantity}</summary>
                  <div className="flex flex-wrap items-start gap-4 pt-2">
                    <label className="w-32 space-y-1 text-sm font-semibold">{t('common.quantity')}
                      <input className={inputClass} type="number" min={0} step={1} required value={group.quantity}
                        onChange={(event) => changeGroup({ ...group, quantity: Number(event.target.value) })} />
                    </label>
                    <fieldset className="min-w-40 flex-1">
                      <legend className="text-sm font-semibold">{t('mealCombo.categoryChoices')}</legend>
                      <div className="grid gap-2 sm:grid-cols-2">
                        {categories.map((category) => (
                          <label key={category.id} className="flex min-h-10 gap-2 rounded-lg bg-white p-2 text-sm">
                            <input type="checkbox" checked={group.category_ids.includes(category.id)} onChange={() => toggle('category_ids', category.id)} />
                            {category.label}
                          </label>
                        ))}
                      </div>
                    </fieldset>
                    <fieldset className="min-w-44 flex-1">
                      <legend className="text-sm font-semibold">{t('mealCombo.itemChoices')}</legend>
                      <div className="max-h-56 space-y-2 overflow-y-auto">
                        {availableItems.map((item) => (
                          <label key={item.id} className="flex min-h-10 gap-2 rounded-lg bg-white p-2 text-sm">
                            <input type="checkbox" checked={group.item_ids.includes(item.id!)} onChange={() => toggle('item_ids', item.id!)} />
                            {itemLabel(item)}
                          </label>
                        ))}
                      </div>
                    </fieldset>
                  </div>
                </details>
              )
            })}
            <div className="flex justify-end gap-3">
              <Button type="button" variant="secondary" onClick={() => { setEditor(null); setError('') }}>{t('common.cancel')}</Button>
              <Button type="submit">{t(saving ? 'common.loading' : 'common.save')}</Button>
            </div>
          </fieldset>
        </form>
      )}
    </Card>
  )
}
