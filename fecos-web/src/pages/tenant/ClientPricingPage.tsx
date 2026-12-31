import { useRef, useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { zodResolver } from '@hookform/resolvers/zod'
import toast from 'react-hot-toast'
import { Plus, Pencil, Trash2, X, DollarSign, Upload, ChevronRight } from 'lucide-react'
import { clientRatesApi, type ClientRateRecord, type ImportResult } from '@/api/clientRates'
import { clientsApi } from '@/api/clients'
import { productsApi } from '@/api/products'
import { SearchableDropdown, type DropdownOption } from '@/components/ui/SearchableDropdown'
import { ListShell, ListPager, EmptyState } from '@/components/ui'
import { useDialogs } from '@/components/ui/DialogProvider'
import { useAuthStore } from '@/store/authStore'

const PAGE_SIZE = 20
const PRIMARY = { backgroundColor: 'var(--color-primary)' }

function fmtRate(n: number) {
  return `$${n.toFixed(3)}`
}

// ── Create / Edit rate panel ────────────────────────────────────────────────────
const schema = z.object({
  clientId:  z.string().min(1, 'Required'),
  productId: z.string().min(1, 'Required'),
  rate:      z.string().min(1, 'Required'),
})
type FormData = z.infer<typeof schema>

function RateFormPanel({
  open, onClose, rate, clientOptions, productOptions,
}: {
  open: boolean
  onClose: () => void
  rate?: ClientRateRecord
  clientOptions: DropdownOption[]
  productOptions: DropdownOption[]
}) {
  const qc = useQueryClient()
  const isEdit = !!rate
  const { handleSubmit, watch, setValue, formState: { errors } } = useForm<FormData>({
    resolver: zodResolver(schema),
    defaultValues: {
      clientId:  rate?.clientId ?? '',
      productId: rate?.productId ?? '',
      rate:      rate ? String(rate.ratePerGallon) : '',
    },
  })

  const mutation = useMutation({
    mutationFn: (d: FormData) => {
      const payload = { clientId: d.clientId, productId: d.productId, ratePerGallon: parseFloat(d.rate) }
      return isEdit ? clientRatesApi.update(rate!.id, payload) : clientRatesApi.create(payload)
    },
    onSuccess: () => {
      toast.success(isEdit ? 'Rate updated' : 'Rate added')
      qc.invalidateQueries({ queryKey: ['client-rates'] })
      onClose()
    },
    onError: (e: unknown) =>
      toast.error((e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? 'Failed'),
  })

  if (!open) return null
  return (
    <div className="fixed inset-0 z-50 flex justify-end">
      <div className="absolute inset-0 bg-black/30" />
      <div className="relative bg-white w-full md:w-[440px] h-full shadow-2xl flex flex-col">
        <div className="flex items-center justify-between px-5 py-4 shrink-0" style={{ borderBottom: '1px solid rgba(0,0,0,0.07)' }}>
          <div className="flex items-center gap-3">
            <div className="w-8 h-8 rounded-lg flex items-center justify-center" style={PRIMARY}>
              <DollarSign size={14} className="text-white" />
            </div>
            <h2 className="text-sm font-semibold text-gray-900">{isEdit ? 'Edit Rate' : 'New Rate'}</h2>
          </div>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 p-1 rounded-md hover:bg-gray-100"><X size={16} /></button>
        </div>

        <form onSubmit={handleSubmit(d => mutation.mutate(d))} className="flex flex-col flex-1 min-h-0">
          <div className="flex-1 overflow-y-auto px-5 py-5 space-y-5">
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Client <span className="text-red-500">*</span></label>
              {isEdit ? (
                <p className="h-10 flex items-center px-3 text-sm rounded-lg bg-gray-50 border border-gray-200 text-gray-700">{rate!.clientName}</p>
              ) : (
                <SearchableDropdown
                  value={watch('clientId') || null}
                  onChange={v => setValue('clientId', v ?? '')}
                  options={clientOptions}
                  placeholder="Select client"
                  searchPlaceholder="Search clients…"
                  showClear={false}
                />
              )}
              {errors.clientId && <p className="text-red-500 text-xs">{errors.clientId.message}</p>}
            </div>
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Product <span className="text-red-500">*</span></label>
              {isEdit ? (
                <p className="h-10 flex items-center px-3 text-sm rounded-lg bg-gray-50 border border-gray-200 text-gray-700">{rate!.productName}</p>
              ) : (
                <SearchableDropdown
                  value={watch('productId') || null}
                  onChange={v => setValue('productId', v ?? '')}
                  options={productOptions}
                  placeholder="Select product"
                  searchPlaceholder="Search products…"
                  showClear={false}
                />
              )}
              {errors.productId && <p className="text-red-500 text-xs">{errors.productId.message}</p>}
            </div>
            <div className="space-y-1.5">
              <label className="text-xs font-semibold text-gray-500 uppercase tracking-wide">Rate per Gallon <span className="text-red-500">*</span></label>
              <div className="relative">
                <span className="absolute left-3 top-1/2 -translate-y-1/2 text-gray-400 text-sm">$</span>
                <input
                  type="number" step="0.001" min="0"
                  value={watch('rate')}
                  onChange={e => setValue('rate', e.target.value)}
                  placeholder="0.000"
                  className={`w-full h-10 pl-7 pr-3 text-sm rounded-lg border outline-none focus:ring-2 focus:ring-red-100 ${errors.rate ? 'border-red-400' : 'border-gray-200'}`}
                />
              </div>
              <p className="text-xs text-gray-400">Up to 3 decimal places. Totals use the unrounded rate.</p>
              {errors.rate && <p className="text-red-500 text-xs">{errors.rate.message}</p>}
            </div>
          </div>
          <div className="px-5 py-4 flex gap-3 shrink-0" style={{ borderTop: '1px solid rgba(0,0,0,0.07)' }}>
            <button type="button" onClick={onClose} className="flex-1 h-10 text-sm font-medium rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50">Cancel</button>
            <button type="submit" disabled={mutation.isPending} className="flex-1 h-10 text-sm font-semibold text-white rounded-lg disabled:opacity-60" style={PRIMARY}>
              {mutation.isPending ? 'Saving…' : isEdit ? 'Save' : 'Add Rate'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}

// ── Import panel (preview → resolve → commit) ────────────────────────────────────
function ImportPanel({ open, onClose }: { open: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const fileRef = useRef<File | null>(null)
  const [preview, setPreview] = useState<ImportResult | null>(null)
  const [overwriteConflicts, setOverwrite] = useState(false)
  const [includeZeroRate, setIncludeZero] = useState(false)
  const inputRef = useRef<HTMLInputElement>(null)

  const previewMut = useMutation({
    mutationFn: (f: File) => clientRatesApi.preview(f).then(r => r.data.data!),
    onSuccess: setPreview,
    onError: () => toast.error('Could not read the file'),
  })
  const commitMut = useMutation({
    mutationFn: () => clientRatesApi.commit(fileRef.current!, overwriteConflicts, includeZeroRate).then(r => r.data.data!),
    onSuccess: (res) => {
      toast.success(`Imported ${res.created} new, updated ${res.updated}, skipped ${res.skipped}`)
      qc.invalidateQueries({ queryKey: ['client-rates'] })
      onClose()
    },
    onError: () => toast.error('Import failed'),
  })

  function pick(f: File | undefined) {
    if (!f) return
    fileRef.current = f
    setPreview(null)
    previewMut.mutate(f)
  }

  if (!open) return null
  const s = preview?.summary
  return (
    <div className="fixed inset-0 z-50 flex justify-end">
      <div className="absolute inset-0 bg-black/30" />
      <div className="relative bg-white w-full md:w-[560px] h-full shadow-2xl flex flex-col">
        <div className="flex items-center justify-between px-5 py-4 shrink-0" style={{ borderBottom: '1px solid rgba(0,0,0,0.07)' }}>
          <div className="flex items-center gap-3">
            <div className="w-8 h-8 rounded-lg flex items-center justify-center" style={PRIMARY}><Upload size={14} className="text-white" /></div>
            <h2 className="text-sm font-semibold text-gray-900">Import Client Rates</h2>
          </div>
          <button onClick={onClose} className="text-gray-400 hover:text-gray-600 p-1 rounded-md hover:bg-gray-100"><X size={16} /></button>
        </div>

        <div className="flex-1 overflow-y-auto px-5 py-5 space-y-5">
          <div>
            <input ref={inputRef} type="file" accept=".csv,.xlsx,.xls" className="hidden"
              onChange={e => pick(e.target.files?.[0])} />
            <button onClick={() => inputRef.current?.click()}
              className="w-full h-10 text-sm font-medium rounded-lg border border-dashed border-gray-300 text-gray-600 hover:bg-gray-50">
              {fileRef.current ? `Selected: ${fileRef.current.name}` : 'Choose CSV / Excel file'}
            </button>
            <p className="text-xs text-gray-400 mt-2">Columns: Company Name, Product Name, Rate Per Gallon. Nothing is saved until you confirm.</p>
          </div>

          {previewMut.isPending && <p className="text-sm text-gray-500">Reading file…</p>}

          {s && (
            <>
              <div className="grid grid-cols-3 gap-2 text-center">
                <Stat label="New" value={s.newRates} tone="green" />
                <Stat label="Conflicts" value={s.conflictingRate} tone="amber" />
                <Stat label="Same rate" value={s.sameRate} />
                <Stat label="Zero rate" value={s.zeroRate} tone="amber" />
                <Stat label="Blank product" value={s.blankProduct} tone="red" />
                <Stat label="Dup in file" value={s.duplicateInFile} />
                <Stat label="Unknown client" value={s.unknownClient} tone="red" />
                <Stat label="Unknown product" value={s.unknownProduct} tone="red" />
                <Stat label="Invalid rate" value={s.invalidRate} tone="red" />
              </div>

              <div className="space-y-2.5 rounded-lg border border-gray-200 p-3">
                <label className="flex items-center gap-2.5 text-sm text-gray-700">
                  <input type="checkbox" checked={overwriteConflicts} onChange={e => setOverwrite(e.target.checked)} />
                  Overwrite existing rates when the file differs ({s.conflictingRate} conflict{s.conflictingRate !== 1 ? 's' : ''})
                </label>
                <label className="flex items-center gap-2.5 text-sm text-gray-700">
                  <input type="checkbox" checked={includeZeroRate} onChange={e => setIncludeZero(e.target.checked)} />
                  Import zero-rate rows ({s.zeroRate})
                </label>
              </div>

              <div className="rounded-lg border border-gray-200 overflow-hidden">
                <table className="w-full text-xs">
                  <thead><tr className="bg-gray-50 text-gray-500">
                    <th className="text-left px-2 py-1.5">#</th>
                    <th className="text-left px-2 py-1.5">Client</th>
                    <th className="text-left px-2 py-1.5">Product</th>
                    <th className="text-right px-2 py-1.5">Rate</th>
                    <th className="text-left px-2 py-1.5">Status</th>
                  </tr></thead>
                  <tbody className="divide-y divide-gray-100">
                    {preview!.rows.slice(0, 200).map(r => (
                      <tr key={r.rowNum}>
                        <td className="px-2 py-1 text-gray-400">{r.rowNum}</td>
                        <td className="px-2 py-1 text-gray-700 truncate max-w-[120px]">{r.clientName}</td>
                        <td className="px-2 py-1 text-gray-700 truncate max-w-[120px]">{r.productName}</td>
                        <td className="px-2 py-1 text-right text-gray-600">{r.rate != null ? r.rate.toFixed(3) : '—'}</td>
                        <td className="px-2 py-1"><span className="text-[11px]" title={r.message}>{r.status}</span></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                {preview!.rows.length > 200 && <p className="text-xs text-gray-400 px-2 py-1.5">Showing first 200 of {preview!.rows.length} rows.</p>}
              </div>
            </>
          )}
        </div>

        <div className="px-5 py-4 flex gap-3 shrink-0" style={{ borderTop: '1px solid rgba(0,0,0,0.07)' }}>
          <button onClick={onClose} className="flex-1 h-10 text-sm font-medium rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50">Cancel</button>
          <button onClick={() => commitMut.mutate()} disabled={!preview || commitMut.isPending}
            className="flex-1 h-10 text-sm font-semibold text-white rounded-lg disabled:opacity-50" style={PRIMARY}>
            {commitMut.isPending ? 'Importing…' : 'Confirm Import'}
          </button>
        </div>
      </div>
    </div>
  )
}

function Stat({ label, value, tone }: { label: string; value: number; tone?: 'green' | 'amber' | 'red' }) {
  const color = tone === 'green' ? 'text-emerald-600' : tone === 'amber' ? 'text-amber-600' : tone === 'red' ? 'text-red-600' : 'text-gray-700'
  return (
    <div className="rounded-lg border border-gray-200 py-2">
      <p className={`text-lg font-bold ${color}`}>{value}</p>
      <p className="text-[10px] text-gray-500 uppercase tracking-wide">{label}</p>
    </div>
  )
}

// ── Main page ─────────────────────────────────────────────────────────────────
export function ClientPricingPage() {
  const { user } = useAuthStore()
  const qc = useQueryClient()
  const dialogs = useDialogs()
  const canEdit = ['ADMIN', 'MANAGER', 'ACCOUNT_REP'].includes(user?.role ?? '')

  const [clientFilter, setClientFilter] = useState<string | null>(null)
  const [productFilter, setProductFilter] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [formOpen, setFormOpen] = useState(false)
  const [importOpen, setImportOpen] = useState(false)
  const [editing, setEditing] = useState<ClientRateRecord | undefined>()

  const params = {
    clientId: clientFilter || undefined,
    productId: productFilter || undefined,
    page, size: PAGE_SIZE,
  }

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ['client-rates', params],
    queryFn: () => clientRatesApi.list(params),
  })
  const { data: clients = [] } = useQuery({
    queryKey: ['clients-all'],
    queryFn: () => clientsApi.list({ size: 5000 }).then(r => r.data.data?.content ?? []),
  })
  const { data: products = [] } = useQuery({
    queryKey: ['products-active'],
    queryFn: () => productsApi.list({ isActive: true, size: 5000 }).then(r => r.data.data?.content ?? []),
  })

  const clientOptions: DropdownOption[] = clients.map(c => ({ value: c.id, label: c.companyName }))
  const productOptions: DropdownOption[] = products.map(p => ({ value: p.id, label: p.name }))

  const rates = data?.data?.data?.content ?? []
  const total = data?.data?.data?.totalElements ?? 0
  const totalPages = data?.data?.data?.totalPages ?? 0

  const deleteMut = useMutation({
    mutationFn: (id: string) => clientRatesApi.delete(id),
    onSuccess: () => { toast.success('Rate deleted'); qc.invalidateQueries({ queryKey: ['client-rates'] }) },
    onError: () => toast.error('Failed to delete'),
  })

  async function handleDelete(r: ClientRateRecord) {
    const ok = await dialogs.confirm({
      title: 'Delete rate?', danger: true, confirmLabel: 'Delete',
      message: <>Delete the rate for <strong>{r.clientName}</strong> — <strong>{r.productName}</strong>?</>,
    })
    if (ok) deleteMut.mutate(r.id)
  }

  const hasFilters = !!(clientFilter || productFilter)

  return (
    <ListShell
      title="Client Pricing"
      subtitle={`${total} rate${total !== 1 ? 's' : ''}`}
      actions={canEdit && (
        <>
          <button onClick={() => setImportOpen(true)}
            className="flex items-center gap-2 px-4 py-2 text-sm font-medium rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50">
            <Upload size={15} /> Import
          </button>
          <button onClick={() => { setEditing(undefined); setFormOpen(true) }}
            className="flex items-center gap-2 px-4 py-2 text-sm font-semibold text-white rounded-lg" style={PRIMARY}>
            <Plus size={15} /> New Rate
          </button>
        </>
      )}
      filters={<>
        <SearchableDropdown value={clientFilter} onChange={v => { setClientFilter(v); setPage(0) }}
          options={clientOptions} placeholder="All Clients" searchPlaceholder="Search clients…" className="w-60" />
        <SearchableDropdown value={productFilter} onChange={v => { setProductFilter(v); setPage(0) }}
          options={productOptions} placeholder="All Products" searchPlaceholder="Search products…" className="w-60" />
        {hasFilters && (
          <button onClick={() => { setClientFilter(null); setProductFilter(null); setPage(0) }}
            className="text-xs font-medium text-gray-500 hover:text-gray-700 px-2 py-1">Clear</button>
        )}
      </>}
      bottomPager={<ListPager page={page} totalPages={totalPages} total={total} onChange={setPage} />}
    >
      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        <div className="overflow-x-auto"><table className="w-full text-sm">
          <thead>
            <tr style={PRIMARY}>
              {['Client', 'Product', 'Rate / Gallon', 'Updated', ''].map(h => (
                <th key={h} className="text-left px-4 py-3 text-xs font-semibold text-white/90 uppercase tracking-wide">{h}</th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-100">
            {isLoading ? (
              Array.from({ length: 6 }).map((_, i) => (
                <tr key={i}>{Array.from({ length: 5 }).map((_, j) => (
                  <td key={j} className="px-4 py-3"><div className="h-4 bg-gray-100 rounded animate-pulse w-3/4" /></td>
                ))}</tr>
              ))
            ) : isError ? (
              <tr><td colSpan={5} className="py-8 text-center">
                <p className="text-sm font-medium text-gray-700">Couldn’t load rates</p>
                <p className="text-xs text-gray-400 mt-1">The list failed to refresh — this isn’t “no rates”.</p>
                <button onClick={() => refetch()}
                  className="mt-3 text-sm font-medium px-3 py-1.5 rounded-lg border border-gray-200 text-gray-700 hover:bg-gray-50">
                  Retry
                </button>
              </td></tr>
            ) : rates.length === 0 ? (
              <tr><td colSpan={5} className="py-6">
                <EmptyState
                  title={hasFilters ? 'No rates match your filters' : 'No client rates yet'}
                  description={hasFilters ? 'Try adjusting the filters.' : 'Add a rate or import from Excel to get started.'}
                />
              </td></tr>
            ) : rates.map(r => (
              <tr key={r.id} onClick={() => canEdit && (setEditing(r), setFormOpen(true))}
                className={`transition-colors ${canEdit ? 'hover:bg-gray-50 cursor-pointer' : ''}`}>
                <td className="px-4 py-3 font-medium text-gray-900">{r.clientName ?? '—'}</td>
                <td className="px-4 py-3 text-gray-600">{r.productName ?? '—'}</td>
                <td className="px-4 py-3 font-mono font-semibold" style={{ color: 'var(--color-primary)' }}>{fmtRate(r.ratePerGallon)}</td>
                <td className="px-4 py-3 text-gray-500">{new Date(r.updatedAt).toLocaleDateString()}</td>
                <td className="px-4 py-3 text-right">
                  {canEdit ? (
                    <div className="flex items-center justify-end gap-1" onClick={e => e.stopPropagation()}>
                      <button onClick={() => { setEditing(r); setFormOpen(true) }} className="p-1.5 rounded-md hover:bg-gray-100 text-gray-400 hover:text-gray-600"><Pencil size={13} /></button>
                      <button onClick={() => handleDelete(r)} className="p-1.5 rounded-md hover:bg-red-50 text-gray-400 hover:text-red-600"><Trash2 size={13} /></button>
                    </div>
                  ) : <ChevronRight size={14} className="text-gray-300 ml-auto" />}
                </td>
              </tr>
            ))}
          </tbody>
        </table></div>
      </div>

      {formOpen && (
        <RateFormPanel open={formOpen} onClose={() => { setFormOpen(false); setEditing(undefined) }}
          rate={editing} clientOptions={clientOptions} productOptions={productOptions} />
      )}
      <ImportPanel open={importOpen} onClose={() => setImportOpen(false)} />
    </ListShell>
  )
}

export default ClientPricingPage
