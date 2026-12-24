interface ListPagerProps {
  page: number        // 0-based
  totalPages: number
  total: number
  onChange: (page: number) => void
}

/** Shared list pagination — the "Page x of y · n total" control pinned to the sticky footer. */
export function ListPager({ page, totalPages, total, onChange }: ListPagerProps) {
  if (totalPages <= 1) return null
  const canPrev = page > 0
  const canNext = page < totalPages - 1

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
