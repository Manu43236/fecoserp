import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import {
  Building2, Users, CreditCard, Activity, CalendarClock, Monitor, Smartphone, ArrowRight,
} from 'lucide-react'
import { saApi } from '@/api/superadmin'
import { saUsersApi } from '@/api/users'
import api from '@/lib/axios'
import type { ApiResponse, Tenant, SubscriptionStatus } from '@/types'
import { formatSaDate, formatSaDateTime, daysLeftInclusive, initials } from '@/utils/format'

const EXPIRING_SOON_DAYS = 14

interface SignInLog {
  userId: string
  fullName: string
  tenantName: string
  platform: string
  signedInAt: string
}

// KPI card — mirrors the stat-card style used on the other SA pages.
function Kpi({ label, value, sub, color }: { label: string; value: number; sub: string; color?: string }) {
  return (
    <div className="bg-white rounded-xl border border-gray-100 px-4 py-3.5">
      <p className="text-xs text-gray-400">{label}</p>
      <p className={`text-2xl font-bold mt-0.5 ${color ?? 'text-gray-900'}`}>{value}</p>
      <p className="text-[11px] text-gray-400 mt-0.5">{sub}</p>
    </div>
  )
}

function Panel({ title, icon: Icon, children }: { title: string; icon: typeof Activity; children: React.ReactNode }) {
  return (
    <div className="bg-white rounded-xl border border-gray-100 overflow-hidden flex flex-col">
      <div className="flex items-center gap-2 px-4 py-3 border-b border-gray-50">
        <Icon size={15} className="text-gray-400" />
        <span className="text-sm font-semibold text-gray-700">{title}</span>
      </div>
      <div className="flex-1">{children}</div>
    </div>
  )
}

const QUICK_ACTIONS = [
  { label: 'Tenants',       desc: 'Create and manage tenants', to: '/sa/tenants',       icon: Building2 },
  { label: 'Subscriptions', desc: 'Trials and renewals',       to: '/sa/subscriptions', icon: CreditCard },
  { label: 'Users',         desc: 'Accounts across tenants',   to: '/sa/users',         icon: Users },
]

export function SADashboardPage() {
  const tenantsQ = useQuery({
    queryKey: ['sa-tenants'],
    queryFn: () => saApi.listTenants().then(r => r.data.data ?? []),
  })
  const usersQ = useQuery({
    queryKey: ['sa-users'],
    queryFn: () => saUsersApi.list().then(r => r.data.data ?? []),
  })
  const logsQ = useQuery({
    queryKey: ['sa-sign-in-logs'],
    queryFn: () => api.get<ApiResponse<SignInLog[]>>('/api/v1/sa/sign-in-logs', { params: { size: 200 } })
      .then(r => r.data.data ?? []),
  })

  const tenants = tenantsQ.data ?? []
  const users = usersQ.data ?? []
  const recentSignIns = (logsQ.data ?? []).slice(0, 10)

  const countBy = (s: SubscriptionStatus) => tenants.filter(t => t.subscriptionStatus === s).length

  const expiringTrials = tenants
    .filter((t): t is Tenant & { subscriptionEnd: string } => {
      if (t.subscriptionStatus !== 'TRIAL' || !t.subscriptionEnd) return false
      const left = daysLeftInclusive(t.subscriptionEnd)
      return left != null && left >= 1 && left <= EXPIRING_SOON_DAYS
    })
    .sort((a, b) => a.subscriptionEnd.localeCompare(b.subscriptionEnd))

  if (tenantsQ.isError || usersQ.isError) {
    return (
      <div className="p-6">
        <div className="bg-white rounded-xl border border-gray-100 py-16 text-center text-sm text-red-500">
          Couldn’t load dashboard data. Please retry.
        </div>
      </div>
    )
  }

  return (
    <div className="p-6 space-y-5">
      <div>
        <h1 className="text-xl font-bold text-gray-900">Dashboard</h1>
        <p className="text-sm text-gray-400 mt-0.5">Overview across all FECOS tenants</p>
      </div>

      {/* KPIs */}
      {tenantsQ.isLoading ? (
        <div className="grid grid-cols-2 lg:grid-cols-6 gap-3">
          {Array.from({ length: 6 }).map((_, i) => (
            <div key={i} className="h-[74px] bg-white rounded-xl border border-gray-100 animate-pulse" />
          ))}
        </div>
      ) : (
        <div className="grid grid-cols-2 lg:grid-cols-6 gap-3">
          <Kpi label="Tenants"  value={tenants.length}       sub="total"    />
          <Kpi label="Users"    value={users.length}         sub="all tenants" color="text-gray-900" />
          <Kpi label="Trial"    value={countBy('TRIAL')}     sub="on trial"  color="text-blue-600"  />
          <Kpi label="Active"   value={countBy('ACTIVE')}    sub="subscribed" color="text-green-600" />
          <Kpi label="Expired"  value={countBy('EXPIRED')}   sub="lapsed"    color="text-amber-600" />
          <Kpi label="Disabled" value={countBy('DISABLED')}  sub="blocked"   color="text-gray-500"  />
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        {/* Expiring trials */}
        <Panel title={`Expiring Trials · ≤ ${EXPIRING_SOON_DAYS} days`} icon={CalendarClock}>
          {tenantsQ.isLoading ? (
            <div className="py-12 text-center text-sm text-gray-400">Loading…</div>
          ) : expiringTrials.length === 0 ? (
            <div className="py-12 text-center text-sm text-gray-400">No trials expiring soon</div>
          ) : (
            <div className="divide-y divide-gray-50">
              {expiringTrials.map(t => {
                const left = daysLeftInclusive(t.subscriptionEnd)!
                return (
                  <Link
                    key={t.id}
                    to="/sa/subscriptions"
                    className="flex items-center gap-3 px-4 py-3 hover:bg-gray-50/60 transition-colors"
                  >
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-semibold text-gray-900 truncate">{t.companyName}</p>
                      <p className="text-xs text-gray-400">Ends {formatSaDate(t.subscriptionEnd)}</p>
                    </div>
                    <span className={`text-xs font-medium ${left <= 3 ? 'text-red-600' : 'text-amber-700'}`}>
                      {left}d left
                    </span>
                  </Link>
                )
              })}
            </div>
          )}
        </Panel>

        {/* Recent sign-ins */}
        <Panel title="Recent Sign-Ins" icon={Activity}>
          {logsQ.isLoading ? (
            <div className="py-12 text-center text-sm text-gray-400">Loading…</div>
          ) : recentSignIns.length === 0 ? (
            <div className="py-12 text-center text-sm text-gray-400">No sign-ins recorded yet</div>
          ) : (
            <div className="divide-y divide-gray-50">
              {recentSignIns.map((l, i) => (
                <div key={`${l.userId}-${l.signedInAt}-${i}`} className="flex items-center gap-3 px-4 py-2.5">
                  <div className="w-8 h-8 rounded-full bg-slate-100 text-slate-600 flex items-center justify-center text-xs font-bold shrink-0">
                    {initials(l.fullName)}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="text-sm font-medium text-gray-900 truncate">{l.fullName}</p>
                    <p className="text-xs text-gray-400 truncate">{l.tenantName}</p>
                  </div>
                  <div className="flex items-center gap-1.5 text-gray-400 shrink-0">
                    {l.platform === 'MOBILE' ? <Smartphone size={12} /> : <Monitor size={12} />}
                    <span className="text-[11px] text-gray-500">{formatSaDateTime(l.signedInAt)}</span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </Panel>
      </div>

      {/* Quick actions */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        {QUICK_ACTIONS.map(({ label, desc, to, icon: Icon }) => (
          <Link
            key={to}
            to={to}
            className="group bg-white rounded-xl border border-gray-100 px-4 py-4 flex items-center gap-3 hover:border-gray-200 hover:shadow-sm transition-all"
          >
            <div
              className="w-10 h-10 rounded-lg flex items-center justify-center shrink-0"
              style={{ backgroundColor: 'var(--color-primary)' }}
            >
              <Icon size={18} className="text-white" />
            </div>
            <div className="min-w-0 flex-1">
              <p className="text-sm font-semibold text-gray-900">{label}</p>
              <p className="text-xs text-gray-400 truncate">{desc}</p>
            </div>
            <ArrowRight size={15} className="text-gray-300 group-hover:text-gray-500 transition-colors" />
          </Link>
        ))}
      </div>
    </div>
  )
}
