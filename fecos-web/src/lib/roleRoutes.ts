import type { Role } from '@/types'

export const roleHomeMap: Record<Role, string> = {
  SUPER_ADMIN:   '/sa/dashboard',
  ADMIN:         '/dashboard',
  MANAGER:       '/dashboard',
  LAB_TECH:      '/lab/queue',
  ACCOUNT_REP:   '/dashboard',
  TRUCK_DRIVER:  '/login',   // mobile only — redirect away
  SERVICE_TECH:  '/login',   // mobile only — redirect away
}

export const webRoles: Role[] = ['SUPER_ADMIN', 'ADMIN', 'MANAGER', 'LAB_TECH', 'ACCOUNT_REP']

// Single source of truth for which roles may open which tenant route.
// Mirrors the per-role nav in AppLayout.tsx — keep the two in sync.
// ADMIN is included everywhere (ADMIN has every role's permissions).
const ALL_WEB: Role[] = ['ADMIN', 'MANAGER', 'ACCOUNT_REP', 'LAB_TECH']
export const routeAccess: Record<string, Role[]> = {
  '/dashboard':     ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/clients':       ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/client-pricing': ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/leases':        ['ADMIN', 'MANAGER'],
  '/wells':         ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/pump-shop':     ['ADMIN', 'MANAGER'],
  '/reports':       ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/lab/queue':     ALL_WEB,
  '/lab/results':   ALL_WEB,
  '/qc':            ['ADMIN', 'MANAGER', 'LAB_TECH'],
  '/routes':        ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/schedule':      ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/inventory':     ['ADMIN', 'MANAGER'],
  '/plans':         ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/tanks':         ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
  '/yards':         ['ADMIN', 'MANAGER'],
  '/vehicles':      ['ADMIN'],
  '/users':         ['ADMIN'],
  '/masters':       ['ADMIN'],
  '/settings':      ['ADMIN'],
  '/rep/portfolio': ['ADMIN', 'ACCOUNT_REP'],
  '/rep/approvals': ['ADMIN', 'MANAGER', 'ACCOUNT_REP'],
}

// Unlisted paths (redirects, impersonate) fall through as allowed; every real
// page is listed above and ADMIN is always permitted.
export function canAccessPath(role: Role, pathname: string): boolean {
  const allowed = routeAccess[pathname]
  return !allowed || allowed.includes(role)
}
