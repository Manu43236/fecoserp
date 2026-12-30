import { useEffect, useMemo, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Building2, Lock, Palette, Save, Upload, X } from 'lucide-react'
import { authApi, type UpdateBrandingRequest } from '@/api/auth'
import type { TenantConfig } from '@/types'
import { useTenantStore } from '@/store/tenantStore'
import { useDialogs } from '@/components/ui/DialogProvider'
import { Button } from '@/components/ui/Button'
import { onDark, readableOn } from '@/lib/color'

// FECOS brand defaults — the fallback a colour reverts to when left empty.
const FECOS = {
  primaryColor: '#15356B',
  darkColor: '#0C2347',
  accentColor: '#3B82F6',
}

const HEX = /^#[0-9a-fA-F]{6}$/
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const PHONE = /^[0-9()+\-\s]{7,20}$/
const NAME_MAX = 80
const OWNER_MAX = 120

type ColorKey = 'primaryColor' | 'darkColor' | 'accentColor'

const COLOR_FIELDS: { key: ColorKey; label: string; hint: string }[] = [
  { key: 'primaryColor', label: 'Primary', hint: 'Buttons, selected items, list headers' },
  { key: 'darkColor',    label: 'Dark',    hint: 'Sidebar + app-bar background' },
  { key: 'accentColor',  label: 'Accent',  hint: 'Text & icons on the sidebar/app-bar' },
]

interface FormState {
  companyName: string
  ownerName: string
  contactPhone: string
  contactEmail: string
  logoUrl: string
  primaryColor: string
  darkColor: string
  accentColor: string
}

export default function SettingsPage() {
  const dialogs = useDialogs()
  const qc = useQueryClient()
  const applyTheme = useTenantStore(s => s.applyTheme)
  const config = useTenantStore(s => s.config)
  const logoInput = useRef<HTMLInputElement>(null)

  const { data: settings, isLoading } = useQuery({
    queryKey: ['tenant-settings'],
    queryFn: () => authApi.tenantSettings().then(r => r.data.data!),
  })

  const [form, setForm] = useState<FormState | null>(null)
  const [logoUploading, setLogoUploading] = useState(false)

  // Prefill once the authenticated settings load.
  useEffect(() => {
    if (settings && !form) {
      setForm({
        companyName: settings.companyName ?? '',
        ownerName: settings.ownerName ?? '',
        contactPhone: settings.contactPhone ?? '',
        contactEmail: settings.contactEmail ?? '',
        logoUrl: settings.logoUrl ?? '',
        primaryColor: settings.primaryColor ?? FECOS.primaryColor,
        darkColor: settings.darkColor ?? FECOS.darkColor,
        accentColor: settings.accentColor ?? FECOS.accentColor,
      })
    }
  }, [settings, form])

  const errors = useMemo(() => (form ? validate(form) : {}), [form])
  const hasErrors = Object.keys(errors).length > 0

  const suggestedAccent =
    form && HEX.test(form.darkColor) ? readableOn(form.darkColor) : null

  function set<K extends keyof FormState>(key: K, value: string) {
    setForm(prev => {
      if (!prev) return prev
      const next = { ...prev, [key]: value }
      // Changing Dark re-suggests the on-dark accent; still editable afterwards.
      if (key === 'darkColor' && HEX.test(value)) next.accentColor = readableOn(value)
      return next
    })
  }

  // Reflect branding changes immediately in the running web app, then let the
  // tenant-config/settings queries re-sync. Keeps sidebar/header/logo current.
  function refreshRunningApp(updated: Partial<TenantConfig>) {
    if (config) applyTheme({ ...config, ...updated } as TenantConfig)
    qc.invalidateQueries({ queryKey: ['tenant-config'] })
    qc.invalidateQueries({ queryKey: ['tenant-settings'] })
  }

  const saveMutation = useMutation({
    mutationFn: (data: UpdateBrandingRequest) => authApi.updateBranding(data),
    onSuccess: async (res) => {
      const updated = res.data.data
      if (updated) refreshRunningApp(updated)
      await dialogs.success({
        title: 'Settings saved',
        message: 'Your changes are live on the web now. The mobile app updates on next refresh or sign-in.',
      })
    },
    onError: () =>
      dialogs.error({
        title: 'Could not save',
        message: 'Your settings were not saved. Check the highlighted fields and try again.',
      }),
  })

  async function handleLogoFile(file: File) {
    if (!form) return
    setLogoUploading(true)
    try {
      const res = await authApi.uploadLogo(file)
      const url = res.data.data?.url ?? ''
      setForm(prev => (prev ? { ...prev, logoUrl: url } : prev))
      refreshRunningApp({ logoUrl: url })
      await dialogs.success({ title: 'Logo uploaded', message: 'Your new logo is live.' })
    } catch {
      dialogs.error({ title: 'Upload failed', message: 'The logo could not be uploaded. Try a smaller PNG or JPG.' })
    } finally {
      setLogoUploading(false)
      if (logoInput.current) logoInput.current.value = ''
    }
  }

  function removeLogo() {
    setForm(prev => (prev ? { ...prev, logoUrl: '' } : prev))
  }

  function onSave() {
    if (!form || hasErrors) return
    saveMutation.mutate({
      companyName: form.companyName.trim(),
      ownerName: form.ownerName.trim(),
      contactPhone: form.contactPhone.trim(),
      contactEmail: form.contactEmail.trim(),
      logoUrl: form.logoUrl.trim(),
      primaryColor: form.primaryColor,
      darkColor: form.darkColor,
      accentColor: form.accentColor,
    })
  }

  const dirty = useMemo(() => {
    if (!form || !settings) return false
    return (
      form.companyName !== (settings.companyName ?? '') ||
      form.ownerName !== (settings.ownerName ?? '') ||
      form.contactPhone !== (settings.contactPhone ?? '') ||
      form.contactEmail !== (settings.contactEmail ?? '') ||
      form.logoUrl !== (settings.logoUrl ?? '') ||
      COLOR_FIELDS.some(f => form[f.key] !== (settings[f.key] ?? FECOS[f.key]))
    )
  }, [form, settings])

  const domain = settings?.subdomain
    ? `${settings.subdomain}.fecoserp.com`
    : window.location.hostname

  if (isLoading || !form) {
    return (
      <div className="min-h-full bg-gray-50">
        <div className="max-w-5xl mx-auto px-6 py-8 text-sm text-gray-400">Loading settings…</div>
      </div>
    )
  }

  return (
    <div className="min-h-full bg-gray-50">
      <div className="max-w-5xl mx-auto px-6 py-8">
        <header className="mb-8">
          <div className="flex items-center gap-2 text-sm font-semibold uppercase tracking-widest"
               style={{ color: 'var(--color-primary)' }}>
            <Palette size={16} />
            Workspace
          </div>
          <h1 className="text-2xl font-bold text-gray-900 mt-1">Workspace Settings</h1>
          <p className="text-sm text-gray-500 mt-1">
            Edit your company details, logo and brand colours. These apply across the web app and the mobile app.
          </p>
        </header>

        <div className="grid grid-cols-1 lg:grid-cols-[1fr_380px] gap-8">
          {/* ── Form ─────────────────────────────────────────────── */}
          <div className="space-y-6">
            {/* Company details */}
            <section className="bg-white rounded-xl border border-gray-200 p-5 space-y-4">
              <p className="text-xs font-semibold uppercase tracking-wide text-gray-500">Company</p>

              <TextField
                label="Company Name" required value={form.companyName}
                onChange={v => set('companyName', v)} error={errors.companyName}
                counter={`${form.companyName.trim().length}/${NAME_MAX}`}
              />
              <TextField
                label="Owner Name" required value={form.ownerName}
                onChange={v => set('ownerName', v)} error={errors.ownerName}
              />
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <TextField
                  label="Contact Phone" value={form.contactPhone}
                  onChange={v => set('contactPhone', v)} error={errors.contactPhone}
                  placeholder="(555) 123-4567"
                />
                <TextField
                  label="Contact Email" value={form.contactEmail} type="email"
                  onChange={v => set('contactEmail', v)} error={errors.contactEmail}
                  placeholder="ops@company.com"
                />
              </div>
            </section>

            {/* Logo */}
            <section className="bg-white rounded-xl border border-gray-200 p-5">
              <p className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-3">Company Logo</p>
              <div className="flex items-center gap-4">
                {form.logoUrl ? (
                  <div className="relative group w-28 h-14 rounded border border-gray-200 bg-gray-50 flex items-center justify-center overflow-hidden">
                    <img src={form.logoUrl} alt="Logo" className="w-full h-full object-contain p-1" />
                    <button
                      type="button"
                      onClick={removeLogo}
                      title="Remove logo"
                      className="absolute top-0.5 right-0.5 hidden group-hover:flex bg-white rounded-full p-0.5 shadow"
                    >
                      <X size={11} className="text-gray-500" />
                    </button>
                  </div>
                ) : (
                  <div className="w-28 h-14 rounded border border-dashed border-gray-300 bg-gray-50 flex items-center justify-center">
                    <Building2 size={18} className="text-gray-300" />
                  </div>
                )}
                <div>
                  <label className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs rounded-md border border-gray-200 cursor-pointer hover:bg-gray-50 transition-colors ${logoUploading ? 'opacity-50 pointer-events-none' : ''}`}>
                    <Upload size={12} />
                    {logoUploading ? 'Uploading…' : form.logoUrl ? 'Change Logo' : 'Upload Logo'}
                    <input
                      ref={logoInput}
                      type="file"
                      accept="image/png,image/jpeg,image/webp,image/svg+xml"
                      className="hidden"
                      onChange={e => { const f = e.target.files?.[0]; if (f) handleLogoFile(f) }}
                    />
                  </label>
                  <p className="text-[11px] text-gray-400 mt-1.5">
                    PNG, JPG, WEBP or SVG. Removing clears it when you Save.
                  </p>
                </div>
              </div>
            </section>

            {/* Brand colours */}
            <section className="bg-white rounded-xl border border-gray-200 p-5">
              <p className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-4">Brand Colours</p>
              <div className="space-y-4">
                {COLOR_FIELDS.map(f => (
                  <ColorField
                    key={f.key}
                    label={f.label}
                    hint={f.hint}
                    value={form[f.key]}
                    error={errors[f.key]}
                    onChange={v => set(f.key, v)}
                    note={
                      f.key === 'accentColor' && suggestedAccent
                        ? `Suggested for your Dark colour: ${suggestedAccent.toUpperCase()}`
                        : undefined
                    }
                  />
                ))}
              </div>
            </section>

            {/* Domain + plan (read-only) */}
            <section className="bg-white rounded-xl border border-gray-200 p-5 space-y-4">
              <div>
                <label className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-gray-500 mb-1.5">
                  <Lock size={12} /> Domain
                </label>
                <input
                  value={domain}
                  readOnly disabled
                  className="w-full rounded-lg border border-gray-200 bg-gray-100 px-3 py-2 text-sm text-gray-500 cursor-not-allowed"
                />
                <p className="text-xs text-gray-400 mt-1.5">
                  To change your domain, please connect with the FECOS support team.
                </p>
              </div>
              <div>
                <label className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-gray-500 mb-1.5">
                  <Lock size={12} /> Plan
                </label>
                <input
                  value={settings?.plan ?? '—'}
                  readOnly disabled
                  className="w-full rounded-lg border border-gray-200 bg-gray-100 px-3 py-2 text-sm text-gray-500 cursor-not-allowed"
                />
              </div>
            </section>

            <div className="flex items-center gap-3">
              <Button onClick={onSave} loading={saveMutation.isPending} disabled={hasErrors || !dirty}>
                <Save size={15} className="mr-1.5 inline" />
                Save Changes
              </Button>
              {dirty && !saveMutation.isPending && (
                <span className="text-xs text-amber-600">Unsaved changes</span>
              )}
            </div>
          </div>

          {/* ── Live preview ─────────────────────────────────────── */}
          <div className="lg:sticky lg:top-8 h-fit">
            <p className="text-xs font-semibold uppercase tracking-wide text-gray-500 mb-3">Live Preview</p>
            <Preview
              companyName={form.companyName.trim() || 'Your Company'}
              logoUrl={form.logoUrl}
              colors={{ primaryColor: form.primaryColor, darkColor: form.darkColor, accentColor: form.accentColor }}
            />
          </div>
        </div>
      </div>
    </div>
  )
}

// ── Plain text field ───────────────────────────────────────────────────────────
function TextField({
  label, value, onChange, error, required, type = 'text', placeholder, counter,
}: {
  label: string
  value: string
  onChange: (v: string) => void
  error?: string
  required?: boolean
  type?: string
  placeholder?: string
  counter?: string
}) {
  return (
    <div>
      <label className="block text-xs font-semibold uppercase tracking-wide text-gray-500 mb-1.5">
        {label}{required && <span className="text-red-500 ml-0.5">*</span>}
      </label>
      <input
        value={value}
        type={type}
        placeholder={placeholder}
        onChange={e => onChange(e.target.value)}
        className="w-full rounded-lg border px-3 py-2 text-sm focus:outline-none focus:ring-2"
        style={{ borderColor: error ? '#ef4444' : '#e5e7eb' }}
      />
      {error
        ? <p className="text-xs text-red-500 mt-1">{error}</p>
        : counter && <p className="text-xs text-gray-400 mt-1">{counter}</p>}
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
  companyName, logoUrl, colors,
}: {
  companyName: string
  logoUrl: string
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
        {logoUrl ? (
          <img src={logoUrl} alt="" className="h-6 w-auto max-w-[96px] object-contain" />
        ) : (
          <div className="h-6 w-6 rounded-md grid place-items-center text-[11px] font-bold"
               style={{ backgroundColor: onD, color: d }}>
            {companyName.charAt(0).toUpperCase()}
          </div>
        )}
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

type FieldErrors = Partial<Record<'companyName' | 'ownerName' | 'contactPhone' | 'contactEmail' | ColorKey, string>>

function validate(f: FormState): FieldErrors {
  const errors: FieldErrors = {}
  const name = f.companyName.trim()
  if (!name) errors.companyName = 'Company name is required'
  else if (name.length > NAME_MAX) errors.companyName = `Keep it under ${NAME_MAX} characters`

  const owner = f.ownerName.trim()
  if (!owner) errors.ownerName = 'Owner name is required'
  else if (owner.length > OWNER_MAX) errors.ownerName = `Keep it under ${OWNER_MAX} characters`

  const phone = f.contactPhone.trim()
  if (phone && !PHONE.test(phone)) errors.contactPhone = 'Enter a valid phone number'

  const email = f.contactEmail.trim()
  if (email && !EMAIL.test(email)) errors.contactEmail = 'Enter a valid email'

  for (const field of COLOR_FIELDS) {
    if (!HEX.test(f[field.key])) errors[field.key] = 'Enter a 6-digit hex like #1E3A8A'
  }
  return errors
}
