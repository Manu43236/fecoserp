const DEFAULT_API_URL = 'https://api.fecoserp.com'

/** Explicit VITE_API_URL wins; blank or unset falls back to the production API. */
export function resolveApiBaseUrl(value: string | undefined): string {
  const trimmed = (value ?? '').trim()
  return trimmed === '' ? DEFAULT_API_URL : trimmed
}

export const API_BASE_URL = resolveApiBaseUrl(import.meta.env.VITE_API_URL)
