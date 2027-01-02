import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Search, CreditCard, CalendarClock } from 'lucide-react'
import { saApi } from '@/api/superadmin'
import type { Tenant, SubscriptionStatus } from '@/types'
import { StatusBadge, SubscriptionDialog } from '@/components/superadmin/SubscriptionDialog'

const EXPIRING_SOON_DAYS = 14

// Whole-day delta between today and an end date (YYYY-MM-DD). Positive = days left.
function daysUntil(endIso: string | null): number | null {
  if (!endIso) return null
  const end = new Date(endIso.slice(0, 10) + 'T00:00:00')
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.round((end.getTime() - today.getTime()) / 86_400_000)
}

function fmtDate(iso: string | null): string {
  return iso ? new Date(iso.slice(0, 10) + 'T00:00:00').toLocaleDateString() : '—'
}

function RemainingCell({ tenant }: { tenant: Tenant }) {
  if (tenant.subscriptionDisabled || !tenant.subscriptionEnd) return <span className="text-gray-400">—</span>
  const d = daysUntil(tenant.subscriptionEnd)
  if (d == null) return <span className="text-gray-400">—</span>
  if (d < 0) return <span className="text-amber-700">expired {Math.abs(d)}d ago</span>
  const soon = d <= EXPIRING_SOON_DAYS
  return <span className={soon ? 'text-amber-700 font-medium' : 'text-gray-700'}>{d}d left</span>
}

const STATUS_FILTERS: Array<{ value: 'ALL' | SubscriptionStatus; label: string }> = [
  { value: 'ALL', label: 'All' },
  { value: 'TRIAL', label: 'Trial' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'EXPIRED', label: 'Expired' },
  { value: 'DISABLED', label: 'Disabled' },
]

export function SASubscriptionsPage() {
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState<'ALL' | SubscriptionStatus>('ALL')
  const [subTarget, setSubTarget] = useState<Tenant | undefined>()

  const { data, isLoading } = useQuery({
    queryKey: ['sa-tenants'],
    queryFn: () => saApi.listTenants().then(r => r.data.data),
  })

  const tenants = data ?? []

  const filtered = tenants.filter(t => {
    if (status !== 'ALL' && t.subscriptionStatus !== status) return false
    const q = search.toLowerCase()
    return !q || t.companyName.toLowerCase().includes(q) || t.subdomain.includes(q)
  })

  const total      = tenants.length
  const trialing   = tenants.filter(t => t.subscriptionStatus === 'TRIAL').length
  const activeSubs = tenants.filter(t => t.subscriptionStatus === 'ACTIVE').length
  const expiringSoon = tenants.filter(t => {
    if (t.subscriptionDisabled || t.subscriptionStatus === 'EXPIRED') return false
    const d = daysUntil(t.subscriptionEnd)
    return d != null && d >= 0 && d <= EXPIRING_SOON_DAYS
  }).length

  return (
    <div className="p-6 space-y-5">
      {/* Header */}
      <div>
        <h1 className="text-xl font-bold text-gray-900">Subscriptions</h1>
        <p className="text-sm text-gray-400 mt-0.5">Trial and subscription status across every tenant</p>
      </div>

      {/* Stats */}
      <div className="grid grid-cols-4 gap-3">
        {[
          { label: 'Total',         value: total,        sub: 'tenants',          color: 'text-gray-900'  },
          { label: 'Trial',         value: trialing,     sub: 'on trial',         color: 'text-blue-600'  },
          { label: 'Active',        value: activeSubs,   sub: 'paid',             color: 'text-green-600' },
          { label: 'Expiring Soon', value: expiringSoon, sub: `≤ ${EXPIRING_SOON_DAYS} days`, color: 'text-amber-600' },
        ].map(({ label, value, sub, color }) => (
          <div key={label} className="bg-white rounded-xl border border-gray-100 px-4 py-3.5">
            <p className="text-xs text-gray-400">{label}</p>
            <p className={`text-2xl font-bold mt-0.5 ${color}`}>{value}</p>
            <p className="text-[11px] text-gray-400 mt-0.5">{sub}</p>
          </div>
        ))}
      </div>

      {/* Search + status filter */}
      <div className="flex flex-wrap items-center gap-3">
        <div className="relative max-w-sm flex-1 min-w-[200px]">
          <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-400" />
          <input
            value={search}
            onChange={e => setSearch(e.target.value)}
            placeholder="Search by tenant name or subdomain…"
            className="w-full h-9 pl-9 pr-3 text-sm border border-gray-200 rounded-lg outline-none transition focus:border-blue-400 focus:ring-2 focus:ring-blue-50 bg-white"
          />
        </div>
        <div className="flex gap-1">
          {STATUS_FILTERS.map(f => (
            <button
              key={f.value}
              onClick={() => setStatus(f.value)}
              className={`px-3 py-1.5 text-xs rounded-md border transition-colors ${
                status === f.value ? 'border-transparent text-white' : 'border-gray-200 text-gray-600 hover:bg-gray-50'
              }`}
              style={status === f.value ? { backgroundColor: '#751903' } : undefined}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      {/* Table */}
      <div className="bg-white rounded-xl border border-gray-100 overflow-hidden">
        <div
          className="grid grid-cols-[2fr_1fr_1.3fr_1fr_1fr_1fr_0.6fr] gap-4 px-4 py-3"
          style={{ backgroundColor: 'var(--color-primary)' }}
        >
          {['Tenant', 'Plan', 'Status', 'Start', 'End', 'Remaining', ''].map((h, i) => (
            <span key={i} className="text-xs font-semibold text-white uppercase tracking-wider">{h}</span>
          ))}
        </div>

        <div className="divide-y divide-gray-50">
          {isLoading ? (
            <div className="py-16 text-center text-sm text-gray-400">Loading…</div>
          ) : filtered.length === 0 ? (
            <div className="py-16 text-center">
              <CreditCard size={36} className="mx-auto text-gray-300 mb-3" />
              <p className="text-sm text-gray-400">{search || status !== 'ALL' ? 'No matching tenants' : 'No tenants yet'}</p>
            </div>
          ) : filtered.map(t => (
            <div
              key={t.id}
              className="grid grid-cols-[2fr_1fr_1.3fr_1fr_1fr_1fr_0.6fr] gap-4 px-4 py-3 items-center"
            >
              <div className="min-w-0">
                <p className="text-sm font-semibold text-gray-900 truncate">{t.companyName}</p>
                <p className="text-xs text-gray-400 truncate">{t.subdomain}.fecoserp.com</p>
              </div>
              <span className="inline-flex w-fit items-center px-2 py-0.5 rounded-full text-xs font-medium border bg-gray-50 text-gray-700 border-gray-200">
                {t.plan}
              </span>
              <div>
                <StatusBadge status={t.subscriptionStatus} daysLeft={t.trialDaysRemaining} />
                {t.subscriptionType && (
                  <p className="text-[11px] text-gray-400 mt-0.5">
                    {t.subscriptionType === 'TRIAL' ? 'Trial' : 'Subscription'}
                  </p>
                )}
              </div>
              <span className="text-sm text-gray-700">{fmtDate(t.subscriptionStart)}</span>
              <span className="text-sm text-gray-700">{fmtDate(t.subscriptionEnd)}</span>
              <span className="text-sm"><RemainingCell tenant={t} /></span>
              <div className="flex justify-end">
                <button
                  title="Manage subscription"
                  onClick={() => setSubTarget(t)}
                  className="p-1.5 rounded text-indigo-600 hover:bg-indigo-50 transition-colors"
                >
                  <CalendarClock size={15} />
                </button>
              </div>
            </div>
          ))}
        </div>
      </div>

      {subTarget && (
        <SubscriptionDialog tenant={subTarget} onClose={() => setSubTarget(undefined)} />
      )}
    </div>
  )
}
