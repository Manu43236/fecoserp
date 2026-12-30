import { create } from 'zustand'
import type { TenantConfig } from '@/types'
import { onDark, readableOn } from '@/lib/color'

interface TenantState {
  config: TenantConfig | null
  setConfig: (config: TenantConfig) => void
  applyTheme: (config: TenantConfig) => void
}

export const useTenantStore = create<TenantState>()((set) => ({
  config: null,
  setConfig: (config) => {
    set({ config })
  },
  applyTheme: (config) => {
    const root = document.documentElement
    root.style.setProperty('--color-primary', config.primaryColor)
    root.style.setProperty('--color-dark', config.darkColor)
    root.style.setProperty('--color-accent', config.accentColor)
    // Contrast-safe foreground for text/icons on the dark chrome. Page
    // background is a fixed neutral — backgroundColor is never applied to web.
    root.style.setProperty('--color-on-dark', onDark(config.accentColor, config.darkColor))
    // Contrast-safe foreground for text/icons on primary (buttons, active pills).
    root.style.setProperty('--color-on-primary', readableOn(config.primaryColor))
    if (config.faviconUrl) {
      const link = document.querySelector<HTMLLinkElement>("link[rel~='icon']")
      if (link) link.href = config.faviconUrl
    }
    document.title = `${config.companyName} — FECOS ERP`
    set({ config })
  },
}))
