import api from '@/lib/axios'
import type { ApiResponse, PageResponse } from '@/types'

export interface ClientRateRecord {
  id: string
  clientId: string
  clientName: string | null
  productId: string
  productName: string | null
  ratePerGallon: number
  updatedAt: string
}

export interface ClientRatePayload {
  clientId: string
  productId: string
  ratePerGallon: number
}

export type ImportStatus =
  | 'NEW' | 'SAME_RATE' | 'CONFLICT' | 'DUPLICATE_IN_FILE' | 'ZERO_RATE'
  | 'BLANK_PRODUCT' | 'UNKNOWN_CLIENT' | 'UNKNOWN_PRODUCT' | 'INVALID_RATE'
  | 'CREATED' | 'UPDATED' | 'SKIPPED'

export interface ImportRow {
  rowNum: number
  clientName: string | null
  productName: string | null
  rate: number | null
  status: ImportStatus
  message: string
}

export interface ImportResult {
  preview: boolean
  total: number
  created: number
  updated: number
  skipped: number
  summary: {
    newRates: number
    sameRate: number
    conflictingRate: number
    duplicateInFile: number
    zeroRate: number
    blankProduct: number
    unknownClient: number
    unknownProduct: number
    invalidRate: number
  }
  rows: ImportRow[]
}

function fileForm(file: File): FormData {
  const fd = new FormData()
  fd.append('file', file)
  return fd
}

export const clientRatesApi = {
  list:      (params?: object) => api.get<ApiResponse<PageResponse<ClientRateRecord>>>('/api/v1/client-rates', { params }),
  forClient: (clientId: string) => api.get<ApiResponse<ClientRateRecord[]>>(`/api/v1/client-rates/client/${clientId}`),
  create:    (data: ClientRatePayload) => api.post<ApiResponse<ClientRateRecord>>('/api/v1/client-rates', data),
  update:    (id: string, data: ClientRatePayload) => api.put<ApiResponse<ClientRateRecord>>(`/api/v1/client-rates/${id}`, data),
  delete:    (id: string) => api.delete<ApiResponse<void>>(`/api/v1/client-rates/${id}`),
  preview:   (file: File) =>
    api.post<ApiResponse<ImportResult>>('/api/v1/client-rates/import/preview', fileForm(file),
      { headers: { 'Content-Type': 'multipart/form-data' } }),
  commit:    (file: File, overwriteConflicts: boolean, includeZeroRate: boolean) =>
    api.post<ApiResponse<ImportResult>>('/api/v1/client-rates/import/commit', fileForm(file),
      { headers: { 'Content-Type': 'multipart/form-data' }, params: { overwriteConflicts, includeZeroRate } }),
}
