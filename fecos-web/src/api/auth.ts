import api from '@/lib/axios'
import type { ApiResponse, TenantConfig } from '@/types'

export interface LoginRequest {
  mobileNumber: string
  pin: string
}

export interface LoginResponse {
  token: string
  id: string
  fullName: string
  email: string | null
  role: string
  roles: string[]
  tenantId: string | null
  tenantName: string | null
  primaryColor: string | null
  darkColor: string | null
  accentColor: string | null
}

// Tenant-admin editable settings — the tenant details Super Admin captures at
// onboarding that a tenant may change about itself. No subdomain/domain, plan,
// tenant id or background (fixed neutral) — those are read-only / not brandable.
export interface UpdateBrandingRequest {
  companyName: string
  ownerName: string
  contactPhone?: string
  contactEmail?: string
  logoUrl?: string
  primaryColor: string
  darkColor: string
  accentColor: string
}

// Full editable view for the settings screen (ADMIN-only GET). Includes read-only
// domain + plan for display.
export interface TenantSettings {
  companyName: string
  ownerName: string | null
  contactPhone: string | null
  contactEmail: string | null
  logoUrl: string | null
  primaryColor: string
  darkColor: string
  accentColor: string
  subdomain: string
  plan: string
}

export const authApi = {
  login: (data: LoginRequest) =>
    api.post<ApiResponse<LoginResponse>>('/api/v1/auth/login', data),

  me: () =>
    api.get<ApiResponse<LoginResponse>>('/api/v1/auth/me'),

  tenantConfig: () =>
    api.get<ApiResponse<TenantConfig>>('/api/v1/tenant/config'),

  // Full editable tenant settings (ADMIN). Carries contact details, so it is a
  // separate authenticated endpoint from the public tenantConfig.
  tenantSettings: () =>
    api.get<ApiResponse<TenantSettings>>('/api/v1/tenant/settings'),

  // Tenant-admin self-service settings. The server resolves the tenant from the
  // JWT — the client never sends a tenant/subdomain/domain.
  updateBranding: (data: UpdateBrandingRequest) =>
    api.put<ApiResponse<TenantConfig>>('/api/v1/tenant/branding', data),

  // Logo upload/change for the caller's own tenant (tenant resolved from JWT).
  uploadLogo: (file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    return api.post<ApiResponse<{ url: string }>>('/api/v1/tenant/logo', fd, {
      headers: { 'Content-Type': undefined },
    })
  },
}
