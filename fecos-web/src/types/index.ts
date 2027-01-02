// API response envelope — matches Spring Boot ApiResponse
export interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
  timestamp: string
}

// Spring Data Page wrapper
export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

export type Role =
  | 'SUPER_ADMIN'
  | 'ADMIN'
  | 'MANAGER'
  | 'LAB_TECH'
  | 'ACCOUNT_REP'
  | 'TRUCK_DRIVER'
  | 'SERVICE_TECH'

export interface User {
  id: string
  fullName: string
  mobileNumber: string
  email?: string
  role: Role
  tenantId?: string   // null for SUPER_ADMIN
  isActive: boolean
}

export interface TenantConfig {
  companyName: string
  subdomain: string
  logoUrl?: string
  faviconUrl?: string
  primaryColor: string
  darkColor: string
  accentColor: string
  backgroundColor?: string
  timezone?: string
  subscriptionStatus?: SubscriptionStatus
  trialDaysRemaining?: number | null
}

export type SubscriptionStatus = 'TRIAL' | 'ACTIVE' | 'EXPIRED' | 'DISABLED'
export type SubscriptionType = 'TRIAL' | 'SUBSCRIPTION'

export interface AuthTokens {
  token: string
  expiresAt: string
}

export interface Tenant {
  id: string
  companyName: string
  subdomain: string
  ownerName: string | null
  contactPhone: string | null
  contactEmail: string | null
  primaryColor: string | null
  darkColor: string | null
  accentColor: string | null
  logoUrl: string | null
  plan: string
  active: boolean
  createdAt: string
  subscriptionStatus: SubscriptionStatus
  subscriptionType: SubscriptionType | null
  subscriptionStart: string | null
  subscriptionEnd: string | null
  subscriptionDisabled: boolean
  trialDaysRemaining: number | null
}
