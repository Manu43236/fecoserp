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

// Background is no longer brandable — the page background is a fixed neutral.
// Only the three on-brand colours are editable.
export interface UpdateBrandingRequest {
  companyName: string
  primaryColor: string
  darkColor: string
  accentColor: string
}

export const authApi = {
  login: (data: LoginRequest) =>
    api.post<ApiResponse<LoginResponse>>('/api/v1/auth/login', data),

  me: () =>
    api.get<ApiResponse<LoginResponse>>('/api/v1/auth/me'),

  tenantConfig: () =>
    api.get<ApiResponse<TenantConfig>>('/api/v1/tenant/config'),

  // Tenant-admin self-service branding. The server resolves the tenant from the
  // JWT — the client never sends a tenant/subdomain/domain.
  updateBranding: (data: UpdateBrandingRequest) =>
    api.put<ApiResponse<TenantConfig>>('/api/v1/tenant/branding', data),
}
