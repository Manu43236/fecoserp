import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuthStore } from '@/store/authStore'
import { roleHomeMap, webRoles, canAccessPath } from '@/lib/roleRoutes'

export function AuthGuard() {
  const { isAuthenticated, user } = useAuthStore()

  if (!isAuthenticated) return <Navigate to="/login" replace />

  // Reject mobile-only roles on web
  if (user && !webRoles.includes(user.role)) {
    return <Navigate to="/login" replace />
  }

  return <Outlet />
}

// Per-route role gate: blocks direct-URL access to modules outside a role's
// nav (e.g. Account Rep hitting /users). Redirects to the role's home.
export function RouteRoleGuard() {
  const { user } = useAuthStore()
  const { pathname } = useLocation()
  if (user && !canAccessPath(user.role, pathname)) {
    return <Navigate to={roleHomeMap[user.role]} replace />
  }
  return <Outlet />
}

export function SuperAdminGuard() {
  const { user } = useAuthStore()
  if (user?.role !== 'SUPER_ADMIN') return <Navigate to="/login" replace />
  return <Outlet />
}

export function GuestGuard() {
  const { isAuthenticated, user } = useAuthStore()
  if (isAuthenticated && user) return <Navigate to={roleHomeMap[user.role]} replace />
  return <Outlet />
}
