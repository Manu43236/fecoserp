import { ChevronLeft, ChevronRight } from 'lucide-react'

interface ListPagerProps {
  page: number        // 0-based
  totalPages: number
  total: number
  onChange: (page: number) => void
  compact?: boolean   // top variant: just prev/next + "x / y"
}

/** Shared list pagination. `compact` renders the slim top-of-list control;
 *  the default renders the full "Page x of y · n total" footer control. */
export function ListPager({ page, totalPages, total, onChange, compact }: ListPagerProps) {
  if (totalPages <= 1) return null
  const canPrev = page > 0
  const canNext = page < totalPages - 1

  if (compact) {
    return (
      <div className="flex items-center gap-1">
        <button disabled={!canPrev} onClick={() => onChange(page - 1)}
          className="w-7 h-7 flex items-center justify-center rounded-md border border-gray-200 text-gray-500 disabled:opacity-40 hover:bg-gray-50 transition-colors">
          <ChevronLeft size={14} />
        </button>
        <span className="text-xs text-gray-500 px-1 numeric tabular-nums">{page + 1} / {totalPages}</span>
        <button disabled={!canNext} onClick={() => onChange(page + 1)}
          className="w-7 h-7 flex items-center justify-center rounded-md border border-gray-200 text-gray-500 disabled:opacity-40 hover:bg-gray-50 transition-colors">
          <ChevronRight size={14} />
        </button>
      </div>
    )
  }

  return (
    <div className="flex items-center justify-between">
      <p className="text-xs text-gray-500 tabular-nums">Page {page + 1} of {totalPages} · {total} total</p>
      <div className="flex gap-2">
        <button disabled={!canPrev} onClick={() => onChange(page - 1)}
          className="px-3 py-1.5 text-xs font-medium rounded-md border border-gray-200 disabled:opacity-40 hover:bg-gray-50 transition-colors">Previous</button>
        <button disabled={!canNext} onClick={() => onChange(page + 1)}
          className="px-3 py-1.5 text-xs font-medium rounded-md border border-gray-200 disabled:opacity-40 hover:bg-gray-50 transition-colors">Next</button>
      </div>
    </div>
  )
}
