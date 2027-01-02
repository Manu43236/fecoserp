import { useTenantStore } from '@/store/tenantStore'

// All timestamps render in the tenant's timezone for consistency across the app.
const tenantTz = () => useTenantStore.getState().config?.timezone || 'America/Chicago'

// Backend sends two shapes: Instant (has trailing 'Z') and LocalDateTime (zone-less,
// stored as UTC wall-clock on the UTC server). A zone-less string is parsed as the
// browser's local time by `new Date`, so normalize it to UTC before display.
const toDate = (iso: string): Date => {
  const hasZone = /[zZ]$|[+-]\d{2}:?\d{2}$/.test(iso)
  return new Date(hasZone ? iso : `${iso}Z`)
}

// Date
export const formatDate = (iso: string) =>
  toDate(iso).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric', timeZone: tenantTz() })

export const formatDateTime = (iso: string) =>
  toDate(iso).toLocaleString('en-US', { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit', timeZone: tenantTz() })

// ── Super Admin formatting ───────────────────────────────────────────────────
// SA tables/dialogs render dates as "04 Jan 2027" (with time where shown). Backend
// sends date-only strings for subscription dates and Instants (…Z) for timestamps;
// a zone-less datetime is treated as UTC, matching the tenant-app convention above.
const saToDate = (iso: string): Date => {
  if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) return new Date(`${iso}T00:00:00`)
  const hasZone = /[zZ]$|[+-]\d{2}:?\d{2}$/.test(iso)
  return new Date(hasZone ? iso : `${iso}Z`)
}

export const formatSaDate = (iso: string | null | undefined): string =>
  iso ? saToDate(iso).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }) : '—'

export const formatSaDateTime = (iso: string | null | undefined): string => {
  if (!iso) return '—'
  const d = saToDate(iso)
  return `${d.toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' })}, ${d.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' })}`
}

// Whole days from today to a date, inclusive of today — matches the backend's
// trialDaysRemaining (last day reads "1d left"). Positive = left, ≤0 = expired.
export const daysLeftInclusive = (endIso: string | null | undefined): number | null => {
  if (!endIso) return null
  const end = new Date(`${endIso.slice(0, 10)}T00:00:00`)
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.round((end.getTime() - today.getTime()) / 86_400_000) + 1
}

// Initials from up to two name words, ignoring punctuation/empty segments so
// "FO-ARP" → "FA" (not "F-"). "?" for a blank name.
export const initials = (name?: string): string =>
  (name?.match(/[A-Za-z0-9]+/g) ?? []).slice(0, 2).map(w => w[0]).join('').toUpperCase() || '?'

// Numbers
export const formatGallons = (n: number) => `${n.toLocaleString()} gal`
export const formatRate    = (n: number) => `${n} gal/day`
export const formatMiles   = (n: number) => `${n.toLocaleString()} mi`

// Currency
export const formatUSD = (n: number) =>
  new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(n)

// GPS
export const formatGps = (lat: number, lng: number) =>
  `${lat.toFixed(6)}, ${lng.toFixed(6)}`

// Off-target detection
export const isOffTarget = (recRate: number, actualRate: number) =>
  Math.abs((actualRate - recRate) / recRate) > 0.1

export const offTargetPercent = (recRate: number, actualRate: number) =>
  (((actualRate - recRate) / recRate) * 100).toFixed(1)
