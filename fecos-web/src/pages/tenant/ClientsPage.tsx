import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { zodResolver } from '@hookform/resolvers/zod'
import toast from 'react-hot-toast'
import {
  Plus, Pencil, Trash2, X, Building2, Phone, Mail,
  MapPin, User, ChevronRight,
} from 'lucide-react'
import { clientsApi, type ClientRecord, type ClientPayload } from '@/api/clients'
import { clientRatesApi } from '@/api/clientRates'
import { yardsApi } from '@/api/yards'
import { BulkUploadButton } from '@/components/ui/BulkUploadButton'
import { usersApi, type UserRecord } from '@/api/users'
import { SearchableDropdown, type DropdownOption } from '@/components/ui/SearchableDropdown'
import { ListShell, ListPager, SearchInput, EmptyState } from '@/components/ui'
import { useDialogs } from '@/components/ui/DialogProvider'
import { useDebounce } from '@/hooks/useDebounce'
import { useAuthStore } from '@/store/authStore'

const PAGE_SIZE = 10

// ── Helpers ───────────────────────────────────────────────────────────────────
function formatPhone(n: string | null) {
  if (!n) return '—'
  const d = n.replace(/\D/g, '')
  if (d.length === 10) return `(${d.slice(0, 3)}) ${d.slice(3, 6)}-${d.slice(6)}`
  return n
}

function formatPhoneInput(raw: string) {
  const d = raw.replace(/\D/g, '').slice(0, 10)
  if (d.length < 4) return d
  if (d.length < 7) return `(${d.slice(0, 3)}) ${d.slice(3)}`
  return `(${d.slice(0, 3)}) ${d.slice(3, 6)}-${d.slice(6)}`
}

function ClientInitials({ name, size = 'sm' }: { name: string; size?: 'sm' | 'lg' }) {
  const initials = name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase()
  const cls = size === 'lg'
    ? 'w-14 h-14 rounded-2xl text-base font-bold'
    : 'w-9 h-9 rounded-full text-xs font-bold'
  return (
    <div
      className={`${cls} flex items-center justify-center shrink-0 text-white`}
      style={{ backgroundColor: 'var(--color-primary)' }}
    >
      {initials}
    </div>
  )
}

function StatusBadge({ active }: { active: boolean }) {
  return (
    <span className={`inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-medium ring-1 ${
      active
        ? 'bg-emerald-50 text-emerald-700 ring-emerald-200'
        : 'bg-gray-50 text-gray-500 ring-gray-200'
    }`}>
      <span className={`w-1.5 h-1.5 rounded-full ${active ? 'bg-emerald-500' : 'bg-gray-400'}`} />
      {active ? 'Active' : 'Inactive'}
    </span>
  )
}

// ── Create / Edit Panel (right slide-over) ────────────────────────────────────
const schema = z.object({
  companyName:    z.string().min(1, 'Required').max(100),
  contactName:    z.string().max(100).optional().or(z.literal('')),
  contactPhone:   z.string().max(20).optional().or(z.literal('')),
  contactEmail:   z.string().email('Invalid email').optional().or(z.literal('')),
  billingAddress: z.string().optional().or(z.literal('')),
  accountRepId:   z.string().optional().or(z.literal('')),
  yardId:         z.string().optional().or(z.literal('')),
  isActive:       z.boolean(),
})
type FormData = z.infer<typeof schema>

function ClientFormPanel({
  open,
  onClose,
  client,
  accountReps,
}: {
  open: boolean
  onClose: () => void
  client?: ClientRecord
  accountReps: UserRecord[]
}) {
  const qc = useQueryClient()
  const isEdit = !!client

  const { register, handleSubmit, watch, setValue, reset, formState: { errors } } = useForm<FormData>({
    resolver: zodResolver(schema),
    defaultValues: {
      companyName:    client?.companyName    ?? '',
      contactName:    client?.contactName    ?? '',
      contactPhone:   client?.contactPhone   ?? '',
      contactEmail:   client?.contactEmail   ?? '',
      billingAddress: client?.billingAddress ?? '',
      accountRepId:   client?.accountRepId   ?? '',
      yardId:         client?.yardId         ?? '',
      isActive:       client?.isActive       ?? true,
    },
  })

  const { data: yards = [] } = useQuery({
    queryKey: ['yards-active'],
    queryFn:  () => yardsApi.listActive().then(r => r.data.data ?? []),
    enabled:  open,
  })
  const yardOptions: DropdownOption[] = yards.map(y => ({ value: y.id, label: y.name }))

  const mutation = useMutation({
    mutationFn: (data: ClientPayload) =>
      isEdit ? clientsApi.update(client!.id, data) : clientsApi.create(data),
    onSuccess: () => {
      toast.success(isEdit ? 'Client updated' : 'Client created')
      qc.invalidateQueries({ queryKey: ['clients'] })
      onClose()
      reset()
    },
    onError: (e: unknown) =>
      toast.error((e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? 'Failed'),
  })

  function onSubmit(data: FormData) {
    mutation.mutate({
      companyName:    data.companyName,
      contactName:    data.contactName    || undefined,
      contactPhone:   data.contactPhone   || undefined,
      contactEmail:   data.contactEmail   || undefined,
      billingAddress: data.billingAddress || undefined,
      accountRepId:   data.accountRepId   || null,
      yardId:         data.yardId         || null,
      isActive:       data.isActive,
    })
  }

  const repOptions: DropdownOption[] = accountReps.map(r => ({
    value: r.id,
    label: r.fullName,
  }))

  if (!open) return null

  return (
    <div className="fixed inset-0 z-50 flex justify-end">
      <div className="absolute inset-0 bg-black/30" />
      <div className="relative bg-white w-full md:w-[440px] h-full shadow-2xl flex flex-col">

        {/* Header */}
        <div
          className="flex items-center justify-between px-5 py-4 shrink-0"
          style={{ borderBottom: '1px solid rgba(0,0,0,0.07)' }}
        >
          <div className="flex items-center gap-3">
            <div
              className="w-8 h-8 rounded-lg flex items-center justify-center"
              style={{ backgroundColor: 'var(--color-primary)' }}
            >
              <Building2 size={14} className="text-white" />
            </div>
            <h2 className="text-sm font-semibold text-gray-900">
              {isEdit ? 'Edit Client' : 'New Client'}
            </h2>
          </div>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 transition-colors p-1 rounded-md hover:bg-gray-100">
            <X size={16} />
          </button>
        </div>

        {/* Form — scrollable */}
        <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col flex-1 min-h-0">
          <div className="flex-1 overflow-y-auto px-5 py-5 space-y-5">

            {/* Company Name */}
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">
                Company Name <span className="text-red-500">*</span>
              </label>
              <input
                {...register('companyName')}
                placeholder="e.g. Fasken Oil and Ranch"
                className={`w-full h-10 px-3 text-sm rounded-lg border outline-none transition focus:ring-2 focus:ring-red-100 ${errors.companyName ? 'border-red-400' : 'border-gray-200'}`}
              />
              {errors.companyName && <p className="text-red-500 text-xs">{errors.companyName.message}</p>}
            </div>

            <div className="border-t border-gray-100" />

            {/* Contact Person + Phone */}
            <div className="grid grid-cols-2 gap-12">
              <div className="space-y-1.5">
                <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Contact Person</label>
                <input
                  {...register('contactName')}
                  placeholder="Full name"
                  className="w-full h-10 px-3 text-sm rounded-lg border border-gray-200 outline-none transition focus:ring-2 focus:ring-red-100"
                />
              </div>
              <div className="space-y-1.5">
                <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Phone</label>
                <input
                  {...register('contactPhone')}
                  placeholder="(432) 000-0000"
                  onChange={e => setValue('contactPhone', formatPhoneInput(e.target.value))}
                  className="w-full h-10 px-3 text-sm rounded-lg border border-gray-200 outline-none transition focus:ring-2 focus:ring-red-100"
                />
              </div>
            </div>

            {/* Email */}
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Email</label>
              <input
                {...register('contactEmail')}
                placeholder="contact@company.com"
                className={`w-full h-10 px-3 text-sm rounded-lg border outline-none transition focus:ring-2 focus:ring-red-100 ${errors.contactEmail ? 'border-red-400' : 'border-gray-200'}`}
              />
              {errors.contactEmail && <p className="text-red-500 text-xs">{errors.contactEmail.message}</p>}
            </div>

            {/* Billing Address */}
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Billing Address</label>
              <textarea
                {...register('billingAddress')}
                rows={3}
                placeholder="Street, City, State, ZIP"
                className="w-full px-3 py-2.5 text-sm rounded-lg border border-gray-200 outline-none transition focus:ring-2 focus:ring-red-100 resize-none"
              />
            </div>

            <div className="border-t border-gray-100" />

            {/* Account Rep */}
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Account Representative</label>
              <SearchableDropdown
                value={watch('accountRepId') || null}
                onChange={v => setValue('accountRepId', v ?? '')}
                options={repOptions}
                placeholder="Select account rep"
                searchPlaceholder="Search reps…"
                showClear={false}
              />
            </div>

            {/* Yard (optional) */}
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">
                Yard <span className="text-gray-400 font-normal normal-case">(optional)</span>
              </label>
              <SearchableDropdown
                value={watch('yardId') || null}
                onChange={v => setValue('yardId', v ?? '')}
                options={yardOptions}
                placeholder="Select yard"
                searchPlaceholder="Search yards…"
                showClear
              />
            </div>

            {/* Status toggle — edit only */}
            {isEdit && (
              <>
                <div className="border-t border-gray-100" />
                <div className="space-y-1.5">
                  <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Status</label>
                  <button
                    type="button"
                    onClick={() => setValue('isActive', !watch('isActive'))}
                    className="flex items-center gap-3 w-full px-3 py-2.5 rounded-lg border border-gray-200 hover:bg-gray-50 transition-colors"
                  >
                    <div className={`relative w-9 h-5 rounded-full transition-colors duration-200 shrink-0 ${watch('isActive') ? 'bg-emerald-500' : 'bg-gray-300'}`}>
                      <span className={`absolute top-0.5 w-4 h-4 bg-white rounded-full shadow transition-transform duration-200 ${watch('isActive') ? 'translate-x-4' : 'translate-x-0.5'}`} />
                    </div>
                    <span className="text-sm font-medium text-gray-700">
                      {watch('isActive') ? 'Active' : 'Inactive'}
                    </span>
                  </button>
                </div>
              </>
            )}
          </div>

          {/* Footer */}
          <div
            className="px-5 py-4 flex gap-3 shrink-0"
            style={{ borderTop: '1px solid rgba(0,0,0,0.07)' }}
          >
            <button
              type="button"
              onClick={onClose}
              className="flex-1 h-10 text-sm font-medium rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50 transition-colors"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={mutation.isPending}
              className="flex-1 h-10 text-sm font-semibold text-white rounded-lg transition disabled:opacity-60"
              style={{ backgroundColor: 'var(--color-primary)' }}
            >
              {mutation.isPending ? 'Saving…' : isEdit ? 'Save Changes' : 'Create Client'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ── Pricing tab (inside the client detail drawer) ─────────────────────────────
function ClientPricingSection({ clientId }: { clientId: string }) {
  const { data: rates = [], isLoading } = useQuery({
    queryKey: ['client-rates', 'for-client', clientId],
    queryFn: () => clientRatesApi.forClient(clientId).then(r => r.data.data ?? []),
  })
  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <p className="text-[11px] text-gray-400 uppercase tracking-wide font-semibold">Pricing</p>
        <a href="/client-pricing" className="text-xs font-medium" style={{ color: 'var(--color-primary)' }}>Manage</a>
      </div>
      {isLoading ? (
        <div className="h-4 bg-gray-100 rounded animate-pulse w-2/3" />
      ) : rates.length === 0 ? (
        <p className="text-sm text-gray-400">No product rates set for this client.</p>
      ) : (
        <div className="space-y-1.5">
          {rates.map(r => (
            <div key={r.id} className="flex items-center justify-between text-sm">
              <span className="text-gray-700 truncate pr-3">{r.productName}</span>
              <span className="font-mono font-semibold shrink-0" style={{ color: 'var(--color-primary)' }}>${r.ratePerGallon.toFixed(3)}</span>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

// ── Detail Drawer ─────────────────────────────────────────────────────────────
function ClientDrawer({
  client,
  onClose,
  onEdit,
  onDelete,
  canEdit,
}: {
  client: ClientRecord
  onClose: () => void
  onEdit: () => void
  onDelete: () => void
  canEdit: boolean
}) {
  return (
    <div className="fixed inset-0 z-40 flex justify-end">
      <div className="absolute inset-0 bg-black/30" />
      <div className="relative bg-white w-96 h-full shadow-2xl flex flex-col">

        {/* Header */}
        <div className="flex items-center justify-between px-5 py-4 border-b border-gray-100 shrink-0">
          <h3 className="text-sm font-semibold text-gray-900">Client Details</h3>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 transition-colors p-1 rounded-md hover:bg-gray-100">
            <X size={16} />
          </button>
        </div>

        {/* Body */}
        <div className="flex-1 overflow-y-auto px-5 py-5 space-y-5">
          <div className="flex items-start gap-4">
            <ClientInitials name={client.companyName} size="lg" />
            <div className="min-w-0 pt-1">
              <p className="font-semibold text-gray-900 text-base leading-tight">{client.companyName}</p>
              <div className="mt-2">
                <StatusBadge active={client.isActive} />
              </div>
            </div>
          </div>

          <div className="border-t border-gray-100" />

          <div className="space-y-4">
            {client.contactName && (
              <div className="flex items-start gap-3">
                <User size={14} className="text-gray-400 mt-0.5 shrink-0" />
                <div>
                  <p className="text-[11px] text-gray-400 uppercase tracking-wide font-semibold">Contact Person</p>
                  <p className="text-sm text-gray-800 mt-0.5">{client.contactName}</p>
                </div>
              </div>
            )}
            {client.contactPhone && (
              <div className="flex items-start gap-3">
                <Phone size={14} className="text-gray-400 mt-0.5 shrink-0" />
                <div>
                  <p className="text-[11px] text-gray-400 uppercase tracking-wide font-semibold">Phone</p>
                  <p className="text-sm text-gray-800 mt-0.5">{formatPhone(client.contactPhone)}</p>
                </div>
              </div>
            )}
            {client.contactEmail && (
              <div className="flex items-start gap-3">
                <Mail size={14} className="text-gray-400 mt-0.5 shrink-0" />
                <div>
                  <p className="text-[11px] text-gray-400 uppercase tracking-wide font-semibold">Email</p>
                  <p className="text-sm text-gray-800 mt-0.5 break-all">{client.contactEmail}</p>
                </div>
              </div>
            )}
            {client.billingAddress && (
              <div className="flex items-start gap-3">
                <MapPin size={14} className="text-gray-400 mt-0.5 shrink-0" />
                <div>
                  <p className="text-[11px] text-gray-400 uppercase tracking-wide font-semibold">Billing Address</p>
                  <p className="text-sm text-gray-800 mt-0.5 whitespace-pre-wrap">{client.billingAddress}</p>
                </div>
              </div>
            )}
            {client.accountRepName && (
              <div className="flex items-start gap-3">
                <User size={14} className="text-gray-400 mt-0.5 shrink-0" />
                <div>
                  <p className="text-[11px] text-gray-400 uppercase tracking-wide font-semibold">Account Rep</p>
                  <p className="text-sm text-gray-800 mt-0.5">{client.accountRepName}</p>
                </div>
              </div>
            )}
          </div>

          <div className="border-t border-gray-100" />
          <ClientPricingSection clientId={client.id} />
        </div>

        {/* Footer */}
        {canEdit && (
          <div className="px-5 py-4 border-t border-gray-100 flex gap-2 shrink-0">
            <button
              onClick={onEdit}
              className="flex-1 flex items-center justify-center gap-2 h-9 text-sm font-medium rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50 transition-colors"
            >
              <Pencil size={13} />
              Edit
            </button>
            <button
              onClick={onDelete}
              className="flex items-center justify-center gap-2 h-9 px-4 text-sm font-medium rounded-lg border border-red-100 text-red-600 hover:bg-red-50 transition-colors"
            >
              <Trash2 size={13} />
              Delete
            </button>
          </div>
        )}
      </div>
    </div>
  )
}

// ── Main Page ─────────────────────────────────────────────────────────────────
export function ClientsPage() {
  const { user } = useAuthStore()
  const qc = useQueryClient()
  const dialogs = useDialogs()
  const canEdit = user?.role === 'ADMIN'

  const [search, setSearch]                     = useState('')
  const [accountRepFilter, setAccountRepFilter] = useState<string | null>(null)
  const [statusFilter, setStatusFilter]         = useState<string | null>(null)
  const [page, setPage]                         = useState(0)
  const [formOpen, setFormOpen]                 = useState(false)
  const [editing, setEditing]                   = useState<ClientRecord | undefined>()
  const [selected, setSelected]                 = useState<ClientRecord | undefined>()

  const debouncedSearch = useDebounce(search)
  const params = {
    search:       debouncedSearch || undefined,
    accountRepId: accountRepFilter || undefined,
    isActive:     statusFilter === null ? undefined : statusFilter === 'active',
    page,
    size: PAGE_SIZE,
  }

  const { data, isLoading } = useQuery({
    queryKey: ['clients', params],
    queryFn:  () => clientsApi.list(params),
  })

  const { data: allUsers = [] } = useQuery({
    queryKey: ['users'],
    queryFn:  () => usersApi.list().then(r => r.data.data),
  })

  const accountReps = allUsers.filter(u => (u.roles ?? []).includes('ACCOUNT_REP'))

  const deleteMutation = useMutation({
    mutationFn: (id: string) => clientsApi.delete(id),
    onSuccess: () => {
      toast.success('Client deleted')
      qc.invalidateQueries({ queryKey: ['clients'] })
      setSelected(undefined)
    },
    onError: () => toast.error('Failed to delete client'),
  })

  const clients    = data?.data?.data?.content      ?? []
  const total      = data?.data?.data?.totalElements ?? 0
  const totalPages = data?.data?.data?.totalPages    ?? 0

  const repFilterOptions: DropdownOption[] = accountReps.map(r => ({ value: r.id, label: r.fullName }))
  const statusOptions: DropdownOption[]    = [
    { value: 'active',   label: 'Active'   },
    { value: 'inactive', label: 'Inactive' },
  ]

  function openCreate() {
    setEditing(undefined)
    setSelected(undefined)
    setFormOpen(true)
  }

  function openEdit(client: ClientRecord) {
    setEditing(client)
    setSelected(undefined)
    setFormOpen(true)
  }

  async function handleDelete(client: ClientRecord) {
    const ok = await dialogs.confirm({
      title: 'Delete client?',
      danger: true,
      confirmLabel: 'Delete',
      message: <>Delete <strong>{client.companyName}</strong>. Its leases, wells, tanks, pumps, and treatment programs must be removed first. This cannot be undone.</>,
    })
    if (ok) deleteMutation.mutate(client.id)
  }

  function handleFilterChange(setter: (v: string | null) => void) {
    return (v: string | null) => { setter(v); setPage(0) }
  }

  const hasFilters = !!(search || accountRepFilter || statusFilter)
  function resetFilters() { setSearch(''); setAccountRepFilter(null); setStatusFilter(null); setPage(0) }

  return (
    <ListShell
      title="Clients"
      subtitle={`${total} client${total !== 1 ? 's' : ''} total`}
      actions={canEdit && (
        <>
          <BulkUploadButton
            label="Bulk Upload"
            templateHeaders={['companyName', 'contactName', 'contactPhone', 'contactEmail', 'billingAddress']}
            templateFilename="clients_template.csv"
            templateSampleRow={['Fasken Oil and Ranch', 'James Fasken', '(432) 555-0101', 'jfasken@faskenoil.com', '6101 W I-20 Midland TX 79706']}
            notes={[
              'Download the template CSV and open it in Excel or Google Sheets.',
              'Fill in each row — companyName is required; all other fields are optional.',
              'Phone format: (432) 555-0101. Leave blank if unknown.',
              'Save the file as CSV and upload it here.',
              'Duplicate company names will be skipped with an error shown per row.',
            ]}
            onUpload={clientsApi.bulkCreate}
            onSuccess={() => qc.invalidateQueries({ queryKey: ['clients'] })}
          />
          <button
            onClick={openCreate}
            className="flex items-center gap-2 px-4 py-2 text-sm font-semibold text-white rounded-lg transition"
            style={{ backgroundColor: 'var(--color-primary)' }}
          >
            <Plus size={15} />
            New Client
          </button>
        </>
      )}
      filters={<>
        <SearchInput value={search} onChange={v => { setSearch(v); setPage(0) }} placeholder="Search companies…" />
        <SearchableDropdown
          value={accountRepFilter}
          onChange={handleFilterChange(setAccountRepFilter)}
          options={repFilterOptions}
          placeholder="All Account Reps"
          searchPlaceholder="Search reps…"
          className="w-52"
        />
        <SearchableDropdown
          value={statusFilter}
          onChange={handleFilterChange(setStatusFilter)}
          options={statusOptions}
          placeholder="All Statuses"
          className="w-40"
        />
        {hasFilters && (
          <button onClick={resetFilters} className="text-xs font-medium text-gray-500 hover:text-gray-700 px-2 py-1 transition-colors">
            Clear
          </button>
        )}
      </>}
      bottomPager={<ListPager page={page} totalPages={totalPages} total={total} onChange={setPage} />}
    >
      {/* Table */}
      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <thead>
            <tr style={{ backgroundColor: 'var(--color-primary)' }}>
              {['Company', 'Contact Person', 'Phone', 'Account Rep', 'Status', ''].map(h => (
                <th key={h} className="text-left px-4 py-3 text-xs font-semibold text-white/90 uppercase tracking-wide">
                  {h}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-100">
            {isLoading ? (
              Array.from({ length: 5 }).map((_, i) => (
                <tr key={i}>
                  {Array.from({ length: 6 }).map((_, j) => (
                    <td key={j} className="px-4 py-3">
                      <div className="h-4 bg-gray-100 rounded animate-pulse w-3/4" />
                    </td>
                  ))}
                </tr>
              ))
            ) : clients.length === 0 ? (
              <tr>
                <td colSpan={6} className="py-6">
                  <EmptyState
                    title={hasFilters ? 'No clients match your filters' : 'No clients yet'}
                    description={hasFilters ? 'Try adjusting the search or filters.' : 'Create your first client to get started.'}
                    action={hasFilters
                      ? <button onClick={resetFilters} className="text-sm font-medium" style={{ color: 'var(--color-primary)' }}>Clear filters</button>
                      : canEdit
                        ? <button onClick={openCreate} className="flex items-center gap-2 px-4 py-2 text-sm font-semibold text-white rounded-lg" style={{ backgroundColor: 'var(--color-primary)' }}><Plus size={15} /> New Client</button>
                        : undefined}
                  />
                </td>
              </tr>
            ) : (
              clients.map(client => (
                <tr
                  key={client.id}
                  onClick={() => { setSelected(client); setFormOpen(false) }}
                  className="hover:bg-gray-50 cursor-pointer transition-colors"
                >
                  <td className="px-4 py-3">
                    <div className="flex items-center gap-3">
                      <ClientInitials name={client.companyName} />
                      <div>
                        {client.refNumber && <span className="block font-mono text-[11px] font-semibold" style={{ color: 'var(--color-primary)' }}>{client.refNumber}</span>}
                        <span className="font-medium text-gray-900">{client.companyName}</span>
                      </div>
                    </div>
                  </td>
                  <td className="px-4 py-3 text-gray-600">{client.contactName ?? '—'}</td>
                  <td className="px-4 py-3 text-gray-600">{formatPhone(client.contactPhone)}</td>
                  <td className="px-4 py-3 text-gray-600">{client.accountRepName ?? '—'}</td>
                  <td className="px-4 py-3"><StatusBadge active={client.isActive} /></td>
                  <td className="px-4 py-3 text-right">
                    <ChevronRight size={14} className="text-gray-400 ml-auto" />
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table></div>
      </div>

      {/* Right panels — only one open at a time */}
      {formOpen && (
        <ClientFormPanel
          open={formOpen}
          onClose={() => { setFormOpen(false); setEditing(undefined) }}
          client={editing}
          accountReps={accountReps}
        />
      )}

      {selected && !formOpen && (
        <ClientDrawer
          client={selected}
          onClose={() => setSelected(undefined)}
          onEdit={() => openEdit(selected)}
          onDelete={() => handleDelete(selected)}
          canEdit={canEdit}
        />
      )}
    </ListShell>
  )
}
