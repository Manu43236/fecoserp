import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { zodResolver } from '@hookform/resolvers/zod'
import toast from 'react-hot-toast'
import { Plus, X, Cylinder, ChevronRight, Pencil, Trash2 } from 'lucide-react'
import { tanksApi, type TankRecord, type TankPayload, type TankStatus, type TankOwner } from '@/api/tanks'
import { clientsApi } from '@/api/clients'
import { SearchableDropdown, type DropdownOption } from '@/components/ui/SearchableDropdown'
import { ListShell, ListPager, SearchInput, EmptyState } from '@/components/ui'
import { useDialogs } from '@/components/ui/DialogProvider'
import { useDebounce } from '@/hooks/useDebounce'
import { useAuthStore, hasAnyRole } from '@/store/authStore'

const PAGE_SIZE = 20
const OTHERS = '__OTHERS__'

const OWNER_FILTER_OPTIONS: DropdownOption[] = [
  { value: 'OWN',         label: 'Own'       },
  { value: 'THIRD_PARTY', label: '3rd Party' },
]

function ownerLabel(t: TankRecord): string {
  if (t.owner === 'OWN') return 'Own'
  return t.ownerClientName ?? t.thirdPartyName ?? '3rd Party'
}

const STATUS_LABEL: Record<TankStatus, string> = {
  AVAILABLE: 'Available',
  ASSIGNED:  'Assigned',
  INSTALLED: 'Installed',
  CLEANING:  'Cleaning',
}


const STATUS_FILTER_OPTIONS: DropdownOption[] = [
  { value: 'AVAILABLE', label: 'Available' },
  { value: 'ASSIGNED',  label: 'Assigned'  },
  { value: 'INSTALLED', label: 'Installed'  },
  { value: 'CLEANING',  label: 'Cleaning'   },
]

function StatusBadge({ status }: { status: TankStatus }) {
  const map: Record<TankStatus, { bg: string; text: string; ring: string; dot: string }> = {
    AVAILABLE: { bg: 'bg-emerald-50', text: 'text-emerald-700', ring: 'ring-emerald-200', dot: 'bg-emerald-500' },
    ASSIGNED:  { bg: 'bg-blue-50',    text: 'text-blue-700',    ring: 'ring-blue-200',    dot: 'bg-blue-500'    },
    INSTALLED: { bg: 'bg-amber-50',   text: 'text-amber-700',   ring: 'ring-amber-200',   dot: 'bg-amber-400'   },
    CLEANING:  { bg: 'bg-gray-50',    text: 'text-gray-500',    ring: 'ring-gray-200',    dot: 'bg-gray-400'    },
  }
  const s = map[status]
  return (
    <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-medium ring-1 ${s.bg} ${s.text} ${s.ring}`}>
      <span className={`w-1.5 h-1.5 rounded-full ${s.dot}`} />
      {STATUS_LABEL[status]}
    </span>
  )
}

// ── Tank form panel ───────────────────────────────────────────────────────────
const tankSchema = z.object({
  serialNumber:    z.string().optional().or(z.literal('')),
  capacityGallons: z.string().refine(v => !isNaN(Number(v)) && Number(v) > 0, 'Must be a positive number'),
  owner:           z.enum(['OWN', 'THIRD_PARTY']),
  clientSel:       z.string().optional().or(z.literal('')),
  thirdPartyName:  z.string().optional().or(z.literal('')),
}).superRefine((d, ctx) => {
  if (d.owner === 'THIRD_PARTY') {
    if (!d.clientSel) {
      ctx.addIssue({ code: 'custom', path: ['clientSel'], message: 'Select a client or "Others"' })
    } else if (d.clientSel === OTHERS && !d.thirdPartyName?.trim()) {
      ctx.addIssue({ code: 'custom', path: ['thirdPartyName'], message: 'Enter the third-party name' })
    }
  }
})
type TankFormData = z.infer<typeof tankSchema>

export function TankFormPanel({ open, onClose, tank, onCreated }: {
  open: boolean; onClose: () => void; tank?: TankRecord; onCreated?: (t: TankRecord) => void
}) {
  const qc = useQueryClient()
  const isEdit = !!tank

  const { data: clients = [] } = useQuery({
    queryKey: ['clients-all'],
    queryFn:  () => clientsApi.list({ size: 500 }).then(r => r.data.data?.content ?? []),
    enabled:  open,
  })
  const clientOptions: DropdownOption[] = [
    ...clients.map(c => ({ value: c.id, label: c.companyName })),
    { value: OTHERS, label: 'Others (not a client)' },
  ]

  const { watch, setValue, handleSubmit, reset, formState: { errors } } = useForm<TankFormData>({
    resolver: zodResolver(tankSchema),
    defaultValues: {
      serialNumber:    tank?.serialNumber ?? '',
      capacityGallons: tank?.capacityGallons?.toString() ?? '',
      owner:           tank?.owner ?? 'OWN',
      clientSel:       tank?.ownerClientId ?? (tank?.thirdPartyName ? OTHERS : ''),
      thirdPartyName:  tank?.thirdPartyName ?? '',
    },
  })

  const owner     = watch('owner')
  const clientSel = watch('clientSel')

  const mutation = useMutation({
    mutationFn: (data: TankPayload) =>
      isEdit ? tanksApi.update(tank!.id, data) : tanksApi.create(data),
    onSuccess: (res) => {
      toast.success(isEdit ? 'Tank updated' : 'Tank registered')
      qc.invalidateQueries({ queryKey: ['tanks'] })
      qc.invalidateQueries({ queryKey: ['tanks-all'] })
      const created = res.data.data
      if (!isEdit && created && onCreated) onCreated(created)
      onClose(); reset()
    },
    onError: (err: any) => toast.error(err?.response?.data?.message ?? 'Failed to save tank'),
  })

  function onSubmit(data: TankFormData) {
    const isThird = data.owner === 'THIRD_PARTY'
    mutation.mutate({
      serialNumber:    data.serialNumber || undefined,
      capacityGallons: parseFloat(data.capacityGallons),
      owner:           data.owner,
      clientId:        isThird && data.clientSel !== OTHERS ? data.clientSel : null,
      thirdPartyName:  isThird && data.clientSel === OTHERS ? data.thirdPartyName!.trim() : null,
    })
  }

  if (!open) return null

  return (
    <div className="fixed inset-0 z-50 flex justify-end">
      <div className="absolute inset-0 bg-black/30" />
      <div className="relative bg-white w-full md:w-[440px] h-full shadow-2xl flex flex-col">
        <div className="flex items-center justify-between px-5 py-4 shrink-0" style={{ borderBottom: '1px solid rgba(0,0,0,0.07)' }}>
          <div className="flex items-center gap-3">
            <div className="w-8 h-8 rounded-lg flex items-center justify-center" style={{ backgroundColor: 'var(--color-primary)' }}>
              <Cylinder size={14} className="text-white" />
            </div>
            <h2 className="text-sm font-semibold text-gray-900">{isEdit ? 'Edit Tank' : 'Register Tank'}</h2>
          </div>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 p-1 rounded-md hover:bg-gray-100 transition-colors">
            <X size={16} />
          </button>
        </div>

        <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col flex-1 min-h-0">
          <div className="flex-1 overflow-y-auto px-5 py-5 space-y-5">

            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Serial Number</label>
              <input
                value={watch('serialNumber') ?? ''}
                onChange={e => setValue('serialNumber', e.target.value)}
                placeholder="Optional — e.g. TK-2024-001"
                className="w-full h-9 px-3 text-sm rounded-lg border border-gray-200 outline-none transition focus:ring-2"
              />
            </div>

            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">
                Capacity (gallons) <span className="text-red-500">*</span>
              </label>
              <input
                type="number" min="1" step="0.01"
                value={watch('capacityGallons') ?? ''}
                onChange={e => setValue('capacityGallons', e.target.value, { shouldValidate: true })}
                placeholder="e.g. 500"
                className="w-full h-9 px-3 text-sm rounded-lg border border-gray-200 outline-none transition focus:ring-2"
              />
              {errors.capacityGallons && <p className="text-red-500 text-xs">{errors.capacityGallons.message}</p>}
            </div>

            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">
                Owner <span className="text-red-500">*</span>
              </label>
              <div className="grid grid-cols-2 gap-2">
                {(['OWN', 'THIRD_PARTY'] as TankOwner[]).map(o => (
                  <button
                    key={o} type="button"
                    onClick={() => setValue('owner', o, { shouldValidate: true })}
                    className={`h-9 text-sm font-medium rounded-lg border transition-colors ${
                      owner === o ? 'text-white border-transparent' : 'text-gray-600 border-gray-200 hover:bg-gray-50'
                    }`}
                    style={owner === o ? { backgroundColor: 'var(--color-primary)' } : undefined}>
                    {o === 'OWN' ? 'Own' : '3rd Party'}
                  </button>
                ))}
              </div>
            </div>

            {owner === 'THIRD_PARTY' && (
              <div className="space-y-1.5">
                <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">
                  Belongs to <span className="text-red-500">*</span>
                </label>
                <SearchableDropdown
                  options={clientOptions}
                  value={clientSel ?? ''}
                  onChange={v => setValue('clientSel', v ?? '', { shouldValidate: true })}
                  placeholder="Select client…"
                  showClear={false}
                />
                {errors.clientSel && <p className="text-red-500 text-xs">{errors.clientSel.message}</p>}
              </div>
            )}

            {owner === 'THIRD_PARTY' && clientSel === OTHERS && (
              <div className="space-y-1.5">
                <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">
                  Third-party name <span className="text-red-500">*</span>
                </label>
                <input
                  value={watch('thirdPartyName') ?? ''}
                  onChange={e => setValue('thirdPartyName', e.target.value, { shouldValidate: true })}
                  placeholder="e.g. North Battery"
                  className="w-full h-9 px-3 text-sm rounded-lg border border-gray-200 outline-none transition focus:ring-2"
                />
                {errors.thirdPartyName && <p className="text-red-500 text-xs">{errors.thirdPartyName.message}</p>}
              </div>
            )}

            <p className="text-xs text-gray-400 bg-gray-50 rounded-lg px-3 py-2.5">
              Tank assignment and level tracking happen at the program level, per line item.
            </p>
          </div>

          <div className="px-5 py-4 flex gap-3 shrink-0" style={{ borderTop: '1px solid rgba(0,0,0,0.07)' }}>
            <button type="button" onClick={onClose}
              className="flex-1 h-10 text-sm font-medium rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50 transition-colors">
              Cancel
            </button>
            <button type="submit" disabled={mutation.isPending}
              className="flex-1 h-10 text-sm font-semibold text-white rounded-lg transition disabled:opacity-60"
              style={{ backgroundColor: 'var(--color-primary)' }}>
              {mutation.isPending ? 'Saving…' : isEdit ? 'Save Changes' : 'Register Tank'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ── Tank detail drawer ─────────────────────────────────────────────────────────
function TankDrawer({ tank, onClose, onEdit, canDelete }: {
  tank: TankRecord; onClose: () => void; onEdit: () => void; canDelete: boolean
}) {
  const qc = useQueryClient()
  const dialogs = useDialogs()

  const deleteMutation = useMutation({
    mutationFn: () => tanksApi.delete(tank.id),
    onSuccess: () => {
      toast.success('Tank deleted')
      qc.invalidateQueries({ queryKey: ['tanks'] })
      onClose()
    },
    onError: (err: any) => toast.error(err?.response?.data?.message ?? 'Failed to delete tank'),
  })

  const markAvailableMutation = useMutation({
    mutationFn: () => tanksApi.markAvailable(tank.id),
    onSuccess: () => {
      toast.success('Tank marked as available')
      qc.invalidateQueries({ queryKey: ['tanks'] })
      onClose()
    },
    onError: () => toast.error('Failed to update tank'),
  })

  const t = tank

  return (
    <div className="fixed inset-0 z-40 flex justify-end">
      <div className="absolute inset-0 bg-black/30" />
      <div className="relative bg-white w-full md:w-[440px] h-full shadow-2xl flex flex-col">

        <div className="px-5 pt-4 pb-3 border-b border-gray-100 shrink-0 space-y-3">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 break-words">
              {t.refNumber && <p className="font-mono text-[11px] font-semibold mb-1" style={{ color: 'var(--color-primary)' }}>{t.refNumber}</p>}
              <p className="text-sm font-semibold text-gray-900">
                {t.serialNumber ?? 'Unnamed Tank'}
                <span className="ml-2 text-xs font-normal text-gray-400">{t.capacityGallons.toLocaleString()} gal</span>
              </p>
            </div>
            <div className="flex items-center gap-1 shrink-0">
              <button onClick={onEdit}
                className="w-8 h-8 flex items-center justify-center rounded-lg border border-gray-200 text-gray-500 hover:bg-gray-50 transition-colors">
                <Pencil size={13} />
              </button>
              {canDelete && (
                <button
                  onClick={async () => {
                    const linked = t.status !== 'AVAILABLE' || !!t.wellName
                    const ok = await dialogs.confirm({
                      title: 'Delete tank?',
                      danger: true,
                      confirmLabel: 'Delete',
                      message: linked ? (
                        <>
                          <strong>{t.serialNumber ?? 'This tank'}</strong> is {t.status === 'AVAILABLE' ? 'linked' : t.status.toLowerCase()}
                          {t.wellName ? <> at <strong>{t.wellName}</strong></> : null}
                          {t.calculatedLevelPct > 0 ? <> and holds <strong>{t.calculatedLevelPct.toFixed(2)}%</strong> chemical</> : null}.
                          Deleting it removes its history and any program link. This cannot be undone.
                        </>
                      ) : 'This cannot be undone.',
                    })
                    if (ok) deleteMutation.mutate()
                  }}
                  disabled={deleteMutation.isPending}
                  className="w-8 h-8 flex items-center justify-center rounded-lg border border-red-100 text-red-500 hover:bg-red-50 transition-colors disabled:opacity-60">
                  <Trash2 size={13} />
                </button>
              )}
              <button onClick={onClose} className="w-8 h-8 flex items-center justify-center text-gray-400 hover:text-gray-600 rounded-md hover:bg-gray-100 transition-colors">
                <X size={16} />
              </button>
            </div>
          </div>
          {canDelete && t.status !== 'AVAILABLE' && (
            <button
              onClick={async () => {
                const ok = await dialogs.confirm({
                  title: 'Mark tank available?',
                  danger: true,
                  confirmLabel: 'Mark Available',
                  message: (
                    <>
                      <strong>{t.serialNumber ?? 'This tank'}</strong> is {t.status.toLowerCase()}
                      {t.wellName ? <> at <strong>{t.wellName}</strong></> : null}
                      {t.calculatedLevelPct > 0 ? <> with <strong>{t.calculatedLevelPct.toFixed(2)}%</strong> chemical</> : null}.
                      Marking it available unlinks it from the well{t.wellName ? ' and its active program' : ''} and clears its level. Continue?
                    </>
                  ),
                })
                if (ok) markAvailableMutation.mutate()
              }}
              disabled={markAvailableMutation.isPending}
              className="h-8 px-3 text-xs font-semibold rounded-lg border border-emerald-200 text-emerald-700 hover:bg-emerald-50 transition-colors disabled:opacity-60">
              Mark Available
            </button>
          )}
        </div>

        <div className="flex-1 overflow-y-auto min-h-0 px-5 py-5 space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div>
              <p className="text-[10px] font-semibold text-gray-400 uppercase tracking-wide">Capacity</p>
              <p className="text-sm text-gray-800 mt-0.5">{t.capacityGallons.toLocaleString()} gal</p>
            </div>
            <div>
              <p className="text-[10px] font-semibold text-gray-400 uppercase tracking-wide">Status</p>
              <div className="mt-0.5"><StatusBadge status={t.status} /></div>
            </div>
            <div>
              <p className="text-[10px] font-semibold text-gray-400 uppercase tracking-wide">Owner</p>
              <p className="text-sm text-gray-800 mt-0.5">{t.owner === 'OWN' ? 'Own' : ownerLabel(t)}</p>
            </div>
            <div>
              <p className="text-[10px] font-semibold text-gray-400 uppercase tracking-wide">Well</p>
              {t.wellName ? (
                <Link to="/wells" className="text-sm mt-0.5 inline-block hover:underline" style={{ color: 'var(--color-primary)' }}>
                  {t.wellName}
                </Link>
              ) : (
                <p className="text-sm text-gray-800 mt-0.5">—</p>
              )}
              {t.leaseName && <p className="text-[11px] text-gray-400 mt-0.5">{t.leaseName}{t.clientName ? ` · ${t.clientName}` : ''}</p>}
            </div>
            {t.installedAt && (
              <div>
                <p className="text-[10px] font-semibold text-gray-400 uppercase tracking-wide">Installed</p>
                <p className="text-sm text-gray-800 mt-0.5">{new Date(t.installedAt).toLocaleDateString()}</p>
              </div>
            )}
            {t.removedAt && (
              <div>
                <p className="text-[10px] font-semibold text-gray-400 uppercase tracking-wide">Last Removed</p>
                <p className="text-sm text-gray-800 mt-0.5">{new Date(t.removedAt).toLocaleDateString()}</p>
              </div>
            )}
          </div>
          <div className="rounded-lg bg-gray-50 px-4 py-3">
            <p className="text-xs text-gray-500">Tank assignment and event history are managed from the <span className="font-semibold text-gray-700">Program</span> line items.</p>
          </div>
        </div>
      </div>
    </div>
  )
}

// ── Main page ─────────────────────────────────────────────────────────────────
export default function TanksPage() {
  const { user } = useAuthStore()
  const canEdit   = hasAnyRole(user, 'ADMIN', 'MANAGER', 'ACCOUNT_REP')
  const canDelete = hasAnyRole(user, 'ADMIN', 'MANAGER')

  const [page, setPage]               = useState(0)
  const [search, setSearch]           = useState('')
  const [statusFilter, setStatusFilter] = useState<string>('')
  const [ownerFilter, setOwnerFilter]   = useState<string>('')
  const [formOpen, setFormOpen]       = useState(false)
  const [editing, setEditing]         = useState<TankRecord | undefined>()
  const [selected, setSelected]       = useState<TankRecord | undefined>()

  const debouncedSearch = useDebounce(search)

  const { data, isLoading } = useQuery({
    queryKey: ['tanks', page, statusFilter, ownerFilter, debouncedSearch],
    queryFn: () => tanksApi.list({
      page, size: PAGE_SIZE,
      ...(statusFilter ? { status: statusFilter } : {}),
      ...(ownerFilter ? { owner: ownerFilter } : {}),
      ...(debouncedSearch ? { search: debouncedSearch } : {}),
    }),
  })

  const tanks      = data?.data?.data?.content       ?? []
  const total      = data?.data?.data?.totalElements ?? 0
  const totalPages = data?.data?.data?.totalPages    ?? 0

  function openCreate() { setEditing(undefined); setSelected(undefined); setFormOpen(true) }
  function openEdit(t: TankRecord) { setEditing(t); setSelected(undefined); setFormOpen(true) }

  const hasFilters = !!(search || statusFilter || ownerFilter)
  function resetFilters() { setSearch(''); setStatusFilter(''); setOwnerFilter(''); setPage(0) }

  return (
    <ListShell
      title="Tanks"
      subtitle={`${total} tank${total !== 1 ? 's' : ''} in registry`}
      actions={canEdit && (
        <button onClick={openCreate}
          className="flex items-center gap-2 px-4 py-2 text-sm font-semibold text-white rounded-lg transition"
          style={{ backgroundColor: 'var(--color-primary)' }}>
          <Plus size={15} /> Register Tank
        </button>
      )}
      filters={<>
        <SearchInput value={search} onChange={v => { setSearch(v); setPage(0) }} placeholder="Search serial / ref…" />
        <div className="w-36">
          <SearchableDropdown
            options={OWNER_FILTER_OPTIONS}
            value={ownerFilter}
            onChange={v => { setOwnerFilter(v ?? ''); setPage(0) }}
            placeholder="All Owners"
            showClear
          />
        </div>
        <div className="w-40">
          <SearchableDropdown
            options={STATUS_FILTER_OPTIONS}
            value={statusFilter}
            onChange={v => { setStatusFilter(v ?? ''); setPage(0) }}
            placeholder="All Statuses"
            showClear
          />
        </div>
        {hasFilters && (
          <button onClick={resetFilters} className="text-xs font-medium text-gray-500 hover:text-gray-700 px-2 py-1 transition-colors">
            Clear
          </button>
        )}
      </>}
      bottomPager={<ListPager page={page} totalPages={totalPages} total={total} onChange={setPage} />}
    >
      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <thead>
            <tr style={{ backgroundColor: 'var(--color-primary)' }}>
              {['Serial No', 'Capacity', 'Owner', 'Well', 'Level', 'Status', ''].map(h => (
                <th key={h} className="text-left px-4 py-3 text-xs font-semibold text-white/90 uppercase tracking-wide">{h}</th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-100">
            {isLoading ? (
              Array.from({ length: 5 }).map((_, i) => (
                <tr key={i}>{Array.from({ length: 7 }).map((_, j) => (
                  <td key={j} className="px-4 py-3"><div className="h-4 bg-gray-100 rounded animate-pulse w-3/4" /></td>
                ))}</tr>
              ))
            ) : tanks.length === 0 ? (
              <tr>
                <td colSpan={7} className="py-6">
                  <EmptyState
                    title={hasFilters ? 'No tanks match your filters' : 'No tanks registered'}
                    description={hasFilters
                      ? 'Try clearing the search or filters.'
                      : 'Register a tank to assign it to a program and track its level.'}
                    action={hasFilters
                      ? <button onClick={resetFilters} className="text-sm font-medium" style={{ color: 'var(--color-primary)' }}>Clear filters</button>
                      : canEdit
                        ? <button onClick={openCreate} className="flex items-center gap-2 px-4 py-2 text-sm font-semibold text-white rounded-lg" style={{ backgroundColor: 'var(--color-primary)' }}><Plus size={15} /> Register Tank</button>
                        : undefined}
                  />
                </td>
              </tr>
            ) : tanks.map(t => (
              <tr key={t.id}
                onClick={() => { setSelected(t); setFormOpen(false) }}
                className="hover:bg-gray-50 cursor-pointer transition-colors">
                <td className="px-4 py-3">
                  {t.refNumber && <span className="block font-mono text-[11px] font-semibold" style={{ color: 'var(--color-primary)' }}>{t.refNumber}</span>}
                  <span className="font-mono text-xs font-semibold text-gray-700">{t.serialNumber ?? '—'}</span>
                </td>
                <td className="px-4 py-3 text-gray-600">{t.capacityGallons.toLocaleString()} gal</td>
                <td className="px-4 py-3 text-xs">
                  {t.owner === 'OWN'
                    ? <span className="text-gray-500">Own</span>
                    : <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700 ring-1 ring-indigo-200 font-medium">{ownerLabel(t)}</span>}
                </td>
                <td className="px-4 py-3 text-gray-600 text-xs">{t.wellName ?? '—'}</td>
                <td className="px-4 py-3 text-xs">
                  {t.status === 'INSTALLED'
                    ? <span className={`font-semibold ${Math.min(t.calculatedLevelPct, 100) <= 10 ? 'text-red-600' : Math.min(t.calculatedLevelPct, 100) <= 20 ? 'text-orange-500' : 'text-gray-700'}`}>
                        {Math.min(Math.round(t.calculatedLevelPct), 100)}%
                      </span>
                    : <span className="text-gray-300">—</span>}
                </td>
                <td className="px-4 py-3"><StatusBadge status={t.status} /></td>
                <td className="px-4 py-3 text-right"><ChevronRight size={14} className="text-gray-400 ml-auto" /></td>
              </tr>
            ))}
          </tbody>
        </table></div>
      </div>

      {formOpen && (
        <TankFormPanel
          open={formOpen}
          onClose={() => { setFormOpen(false); setEditing(undefined) }}
          tank={editing}
        />
      )}

      {selected && !formOpen && (
        <TankDrawer
          tank={selected}
          onClose={() => setSelected(undefined)}
          onEdit={() => openEdit(selected)}
          canDelete={canDelete}
        />
      )}
    </ListShell>
  )
}
