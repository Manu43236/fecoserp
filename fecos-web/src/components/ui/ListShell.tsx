import { type ReactNode } from 'react'

interface ListShellProps {
  title: string
  subtitle?: string
  actions?: ReactNode     // top-right: create button, bulk actions
  filters?: ReactNode     // search + filter dropdowns — kept on a sticky row
  topPager?: ReactNode    // compact pager shown in the sticky filter row
  bottomPager?: ReactNode // full pager pinned to the sticky footer
  children: ReactNode     // the table / list body (the only part that scrolls)
}

/** List-page scaffold: sticky header + filters + pagination, and a single
 *  scroll region for the table body so controls never scroll out of view. */
export function ListShell({ title, subtitle, actions, filters, topPager, bottomPager, children }: ListShellProps) {
  return (
    <div className="flex flex-col h-full">
      {/* Sticky header + filters */}
      <div className="shrink-0 bg-white border-b border-gray-100 px-6 pt-5 pb-3 space-y-3">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h1 className="text-xl font-bold text-gray-900">{title}</h1>
            {subtitle && <p className="text-sm text-gray-500 mt-0.5">{subtitle}</p>}
          </div>
          {actions && <div className="flex items-center gap-3 shrink-0">{actions}</div>}
        </div>
        {(filters || topPager) && (
          <div className="flex items-center justify-between gap-3 flex-wrap">
            <div className="flex items-center gap-2 flex-wrap">{filters}</div>
            {topPager && <div className="shrink-0">{topPager}</div>}
          </div>
        )}
      </div>

      {/* Only this scrolls */}
      <div className="flex-1 min-h-0 overflow-y-auto px-6 py-4">
        {children}
      </div>

      {/* Sticky footer pager */}
      {bottomPager && (
        <div className="shrink-0 bg-white border-t border-gray-100 px-6 py-3">
          {bottomPager}
        </div>
      )}
    </div>
  )
}
