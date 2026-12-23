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
