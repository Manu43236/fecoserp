import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import toast from 'react-hot-toast'
import { saApi, type SubscriptionPayload } from '@/api/superadmin'
import type { Tenant, SubscriptionStatus } from '@/types'

// ── Subscription status badge ───────────────────────────────────────────────────
export const STATUS_STYLES: Record<SubscriptionStatus, string> = {
  TRIAL:    'bg-blue-50 text-blue-700',
  ACTIVE:   'bg-green-50 text-green-700',
  EXPIRED:  'bg-amber-50 text-amber-700',
  DISABLED: 'bg-gray-100 text-gray-500',
}

export function StatusBadge({ status, daysLeft }: { status: SubscriptionStatus; daysLeft?: number | null }) {
  const label = status.charAt(0) + status.slice(1).toLowerCase()
  return (
    <span className={`inline-flex items-center gap-1 text-xs font-medium px-2 py-0.5 rounded-full ${STATUS_STYLES[status]}`}>
      <span className="w-1.5 h-1.5 rounded-full bg-current opacity-70" />
      {label}
      {status === 'TRIAL' && daysLeft != null && <span className="opacity-70">· {daysLeft}d left</span>}
    </span>
  )
}

export function toDateInput(iso: string | null): string {
  return iso ? iso.slice(0, 10) : ''
}

function addDays(fromIso: string, days: number): string {
  const d = fromIso ? new Date(fromIso + 'T00:00:00') : new Date()
  d.setDate(d.getDate() + days)
  return d.toISOString().slice(0, 10)
}

// ── Subscription Dialog ─────────────────────────────────────────────────────────
export function SubscriptionDialog({ tenant, onClose }: { tenant: Tenant; onClose: () => void }) {
  const qc = useQueryClient()
  const [type, setType] = useState<'NONE' | 'TRIAL' | 'SUBSCRIPTION'>(tenant.subscriptionType ?? 'NONE')
  const [startDate, setStartDate] = useState(toDateInput(tenant.subscriptionStart) || new Date().toISOString().slice(0, 10))
  const [endDate, setEndDate] = useState(toDateInput(tenant.subscriptionEnd))
  const [disabled, setDisabled] = useState(tenant.subscriptionDisabled)

  const mutation = useMutation({
    mutationFn: () => {
      const payload: SubscriptionPayload = {
        type: type === 'NONE' ? null : type,
        startDate: type === 'NONE' ? null : startDate,
        endDate: type === 'NONE' ? null : endDate,
        disabled,
      }
      return saApi.updateSubscription(tenant.id, payload)
    },
    onSuccess: () => {
      toast.success('Subscription updated')
      qc.invalidateQueries({ queryKey: ['sa-tenants'] })
      onClose()
    },
    onError: (e: unknown) =>
      toast.error((e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? 'Failed'),
  })

  const needsDates = type !== 'NONE'
  const canSave = !needsDates || (!!startDate && !!endDate && endDate >= startDate)

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40">
      <div className="bg-white rounded-2xl shadow-xl w-full max-w-md">
        <div className="px-6 py-4 border-b flex items-center justify-between">
          <div>
            <h2 className="text-base font-semibold text-gray-900">Subscription</h2>
            <p className="text-xs text-gray-400">{tenant.companyName}</p>
          </div>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 text-lg leading-none">✕</button>
        </div>

        <div className="px-6 py-5 space-y-4">
          <div className="flex items-center gap-2">
            <span className="text-xs text-gray-500">Current:</span>
            <StatusBadge status={tenant.subscriptionStatus} daysLeft={tenant.trialDaysRemaining} />
          </div>

          <div>
            <label className="block text-xs font-medium text-gray-600 mb-1">Type</label>
            <div className="flex gap-2">
              {(['NONE', 'TRIAL', 'SUBSCRIPTION'] as const).map(t => (
                <button
                  key={t}
                  type="button"
                  onClick={() => {
                    setType(t)
                    if (t !== 'NONE' && !endDate) setEndDate(addDays(startDate, t === 'TRIAL' ? 45 : 365))
                  }}
                  className={`flex-1 px-3 py-2 text-xs rounded-md border transition-colors ${
                    type === t ? 'border-transparent text-white' : 'border-gray-200 text-gray-600 hover:bg-gray-50'
                  }`}
                  style={type === t ? { backgroundColor: '#751903' } : undefined}
                >
                  {t === 'NONE' ? 'None' : t === 'TRIAL' ? 'Trial' : 'Subscription'}
                </button>
              ))}
            </div>
          </div>

          {needsDates && (
            <>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-medium text-gray-600 mb-1">Start</label>
                  <input type="date" value={startDate} onChange={e => setStartDate(e.target.value)}
                    className="w-full h-9 px-3 text-sm rounded-md border border-gray-200 outline-none focus:ring-2 focus:ring-red-100" />
                </div>
                <div>
                  <label className="block text-xs font-medium text-gray-600 mb-1">End</label>
                  <input type="date" value={endDate} min={startDate} onChange={e => setEndDate(e.target.value)}
                    className="w-full h-9 px-3 text-sm rounded-md border border-gray-200 outline-none focus:ring-2 focus:ring-red-100" />
                </div>
              </div>
              <div className="flex gap-2">
                {[30, 45, 90].map(d => (
                  <button key={d} type="button" onClick={() => setEndDate(addDays(startDate, d))}
                    className="px-2.5 py-1 text-xs rounded-md border border-gray-200 text-gray-600 hover:bg-gray-50">
                    +{d}d
                  </button>
                ))}
                <span className="text-xs text-gray-400 self-center ml-auto">from start date</span>
              </div>
            </>
          )}

          <label className="flex items-center gap-2 text-sm text-gray-700 pt-1">
            <input type="checkbox" checked={disabled} onChange={e => setDisabled(e.target.checked)} />
            Disable access (blocks login regardless of dates)
          </label>
        </div>

        <div className="flex justify-end gap-2 px-6 py-4 border-t">
          <button onClick={onClose} className="px-4 py-2 text-sm rounded-md border border-gray-200 text-gray-600 hover:bg-gray-50">
            Cancel
          </button>
          <button
            onClick={() => mutation.mutate()}
            disabled={!canSave || mutation.isPending}
            className="px-4 py-2 text-sm rounded-md text-white font-medium disabled:opacity-60"
            style={{ backgroundColor: '#751903' }}
          >
            {mutation.isPending ? 'Saving…' : 'Save'}
          </button>
        </div>
      </div>
    </div>
  )
}
