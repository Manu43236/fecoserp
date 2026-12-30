import { useMemo, useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Lock, Palette, Save } from 'lucide-react'
import { authApi, type UpdateBrandingRequest } from '@/api/auth'
import type { TenantConfig } from '@/types'
import { useTenantStore } from '@/store/tenantStore'
import { useDialogs } from '@/components/ui/DialogProvider'
import { Button } from '@/components/ui/Button'
import { onDark, readableOn } from '@/lib/color'

// FECOS brand defaults — the fallback a field reverts to when left empty.
const FECOS = {
  primaryColor: '#15356B',
  darkColor: '#0C2347',
  accentColor: '#3B82F6',
}

const HEX = /^#[0-9a-fA-F]{6}$/
const NAME_MAX = 80

type ColorKey = 'primaryColor' | 'darkColor' | 'accentColor'

const COLOR_FIELDS: { key: ColorKey; label: string; hint: string }[] = [
  { key: 'primaryColor', label: 'Primary', hint: 'Buttons, selected items, list headers' },
  { key: 'darkColor',    label: 'Dark',    hint: 'Sidebar + app-bar background' },
  { key: 'accentColor',  label: 'Accent',  hint: 'Text & icons on the sidebar/app-bar' },
]

export default function SettingsPage() {
  const dialogs = useDialogs()
  const qc = useQueryClient()
  const config = useTenantStore(s => s.config)
  const applyTheme = useTenantStore(s => s.applyTheme)

  const [companyName, setCompanyName] = useState(config?.companyName ?? '')
  const [colors, setColors] = useState({
    primaryColor: config?.primaryColor ?? FECOS.primaryColor,
    darkColor: config?.darkColor ?? FECOS.darkColor,
    accentColor: config?.accentColor ?? FECOS.accentColor,
  })

  const errors = useMemo(() => validate(companyName, colors), [companyName, colors])
  const hasErrors = Object.keys(errors).length > 0

  // Accent only ever shows on the dark chrome. When the Dark colour reads light
  // the readable accent is black; when it reads dark it's white.
  const suggestedAccent = HEX.test(colors.darkColor) ? readableOn(colors.darkColor) : null

  const mutation = useMutation({
    mutationFn: (data: UpdateBrandingRequest) => authApi.updateBranding(data),
    onSuccess: async (res) => {
      const updated = res.data.data
      if (updated) {
        // Reflect immediately in the running web app, then let the tenant-config
        // query re-fetch on next load so every surface stays in sync.
        applyTheme(updated as TenantConfig)
        qc.setQueryData(['tenant-config'], updated)
      }
      await dialogs.success({
        title: 'Branding saved',
        message: 'Your changes are live on the web now. The mobile app updates on next refresh or sign-in.',
      })
    },
    onError: () =>
      dialogs.error({
        title: 'Could not save',
        message: 'Your branding was not saved. Check the colours and try again.',
      }),
  })

  function setColor(key: ColorKey, value: string) {
    setColors(prev => {
      const next = { ...prev, [key]: value }
      // Changing Dark re-suggests the on-dark accent; the user can still edit
      // the accent afterwards.
      if (key === 'darkColor' && HEX.test(value)) next.accentColor = readableOn(value)
      return next
    })
  }

  function onSave() {
    if (hasErrors) return
    mutation.mutate({ companyName: companyName.trim(), ...colors })
  }

  const dirty =
    companyName !== (config?.companyName ?? '') ||
    COLOR_FIELDS.some(f => colors[f.key] !== (config?.[f.key] ?? FECOS[f.key]))

  const domain = config?.subdomain
    ? `${config.subdomain}.fecoserp.com`
    : window.location.hostname

  return (
    <div className="min-h-full bg-gray-50">
      <div className="max-w-5xl mx-auto px-6 py-8">
        <header className="mb-8">
          <div className="flex items-center gap-2 text-sm font-semibold uppercase tracking-widest"
               style={{ color: 'var(--color-primary)' }}>
            <Palette size={16} />
            Branding
          </div>
          <h1 className="text-2xl font-bold text-gray-900 mt-1">Workspace Settings</h1>
          <p className="text-sm text-gray-500 mt-1">
            Set your company name and brand colours. These apply across the web app and the mobile app.
          </p>
        </header>

        <div className="grid grid-cols-1 lg:grid-cols-[1fr_380px] gap-8">
          {/* ── Form ─────────────────────────────────────────────── */}
          <div className="space-y-6">
            <section className="bg-white rounded-xl border border-gray-200 p-5">
              <label className="block text-xs font-semibold uppercase tracking-wide text-gray-500 mb-1.5">
                Company Name
              </label>
              <input
                value={companyName}
                onChange={e => setCompanyName(e.target.value)}
                maxLength={NAME_MAX + 10}
                placeholder="e.g. Acme Oilfield Services"
                className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none focus:ring-2"
                style={{
                  borderColor: errors.companyName ? '#ef4444' : 'var(--color-border, #e5e7eb)',
                }}
              />
              {errors.companyName
                ? <p className="text-xs text-red-500 mt-1">{errors.companyName}</p>
                : <p className="text-xs text-gray-400 mt-1">{companyName.trim().length}/{NAME_MAX}</p>}
            </section>

            <section className="bg-white rounded-xl border border-gray-200 p-5">
              <p className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-4">
                Brand Colours
              </p>
              <div className="space-y-4">
                {COLOR_FIELDS.map(f => (
                  <ColorField
                    key={f.key}
                    label={f.label}
                    hint={f.hint}
                    value={colors[f.key]}
                    error={errors[f.key]}
                    onChange={v => setColor(f.key, v)}
                    note={
                      f.key === 'accentColor' && suggestedAccent
                        ? `Suggested for your Dark colour: ${suggestedAccent.toUpperCase()}`
                        : undefined
                    }
                  />
                ))}
              </div>
            </section>

            {/* ── Domain (read-only) ───────────────────────────────── */}
            <section className="bg-white rounded-xl border border-gray-200 p-5">
              <label className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-gray-500 mb-1.5">
                <Lock size={12} /> Domain
              </label>
              <input
                value={domain}
                readOnly
                disabled
                className="w-full rounded-lg border border-gray-200 bg-gray-100 px-3 py-2 text-sm text-gray-500 cursor-not-allowed"
              />
              <p className="text-xs text-gray-400 mt-1.5">
                To change your domain, please connect with the FECOS support team.
              </p>
            </section>

            <div className="flex items-center gap-3">
              <Button onClick={onSave} loading={mutation.isPending} disabled={hasErrors || !dirty}>
                <Save size={15} className="mr-1.5 inline" />
                Save Branding
              </Button>
              {dirty && !mutation.isPending && (
                <span className="text-xs text-amber-600">Unsaved changes</span>
              )}
            </div>
          </div>

          {/* ── Live preview ─────────────────────────────────────── */}
          <div className="lg:sticky lg:top-8 h-fit">
            <p className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-3">
              Live Preview
            </p>
            <Preview companyName={companyName.trim() || 'Your Company'} colors={colors} />
          </div>
        </div>
      </div>
    </div>
  )
}

// ── Color field: swatch picker + hex text input, kept in sync ──────────────────
function ColorField({
  label, hint, value, error, onChange, note,
}: {
  label: string
  hint: string
  value: string
  error?: string
  onChange: (v: string) => void
  note?: string
}) {
  const safe = HEX.test(value) ? value : '#000000'
  return (
    <div className="flex items-center gap-3">
      <input
        type="color"
        value={safe}
        onChange={e => onChange(e.target.value.toUpperCase())}
        className="h-10 w-12 shrink-0 cursor-pointer rounded-md border border-gray-200 bg-white p-0.5"
        aria-label={`${label} colour picker`}
      />
      <div className="flex-1">
        <div className="flex items-baseline justify-between">
          <span className="text-sm font-medium text-gray-800">{label}</span>
          <span className="text-[11px] text-gray-400">{hint}</span>
        </div>
        <input
          value={value}
          onChange={e => onChange(e.target.value.toUpperCase())}
          placeholder="#RRGGBB"
          className="mt-1 w-full rounded-md border px-2.5 py-1.5 text-sm font-mono focus:outline-none focus:ring-2"
          style={{ borderColor: error ? '#ef4444' : '#e5e7eb' }}
        />
        {error
          ? <p className="text-xs text-red-500 mt-0.5">{error}</p>
          : note && <p className="text-[11px] text-gray-400 mt-0.5">{note}</p>}
      </div>
    </div>
  )
}

// ── Preview: a sample dark app bar + buttons rendered with the chosen colours ──
function Preview({
  companyName, colors,
}: {
  companyName: string
  colors: Record<ColorKey, string>
}) {
  const p = HEX.test(colors.primaryColor) ? colors.primaryColor : FECOS.primaryColor
  const d = HEX.test(colors.darkColor) ? colors.darkColor : FECOS.darkColor
  const a = HEX.test(colors.accentColor) ? colors.accentColor : FECOS.accentColor
  const onD = onDark(a, d)        // accent on the dark bar (with contrast fallback)
  const onP = readableOn(p)       // readable text on primary
  const pageBg = '#F8FAFC'        // fixed neutral page background (not brandable)

  return (
    <div className="rounded-xl border border-gray-200 overflow-hidden shadow-sm">
      {/* app bar — dark background, accent (on-dark) foreground */}
      <div className="px-4 py-3 flex items-center gap-2" style={{ backgroundColor: d, color: onD }}>
        <div className="h-6 w-6 rounded-md grid place-items-center text-[11px] font-bold"
             style={{ backgroundColor: onD, color: d }}>
          {companyName.charAt(0).toUpperCase()}
        </div>
        <span className="text-sm font-semibold truncate">{companyName}</span>
      </div>
      {/* body */}
      <div className="p-4 space-y-3" style={{ backgroundColor: pageBg }}>
        <div className="rounded-lg bg-white border border-gray-200 p-3">
          <div className="h-2.5 w-24 rounded" style={{ backgroundColor: p }} />
          <div className="h-2 w-40 rounded bg-gray-200 mt-2" />
          <div className="h-2 w-32 rounded bg-gray-200 mt-1.5" />
        </div>
        <div className="flex gap-2">
          <div className="rounded-md px-3 py-1.5 text-xs font-semibold" style={{ backgroundColor: p, color: onP }}>
            Primary
          </div>
          <div className="rounded-md px-3 py-1.5 text-xs font-semibold" style={{ backgroundColor: d, color: onD }}>
            Dark
          </div>
        </div>
      </div>
      {/* swatches */}
      <div className="flex border-t border-gray-100">
        {COLOR_FIELDS.map(f => (
          <div key={f.key} className="flex-1 text-center py-2">
            <div className="h-5 w-5 mx-auto rounded border border-gray-200"
                 style={{ backgroundColor: HEX.test(colors[f.key]) ? colors[f.key] : '#fff' }} />
            <span className="text-[9px] text-gray-400 uppercase tracking-wide">{f.label}</span>
          </div>
        ))}
      </div>
    </div>
  )
}

function validate(name: string, colors: Record<ColorKey, string>): Partial<Record<'companyName' | ColorKey, string>> {
  const errors: Partial<Record<'companyName' | ColorKey, string>> = {}
  const trimmed = name.trim()
  if (!trimmed) errors.companyName = 'Company name is required'
  else if (trimmed.length > NAME_MAX) errors.companyName = `Keep it under ${NAME_MAX} characters`
  for (const f of COLOR_FIELDS) {
    if (!HEX.test(colors[f.key])) errors[f.key] = 'Enter a 6-digit hex like #1E3A8A'
  }
  return errors
}
