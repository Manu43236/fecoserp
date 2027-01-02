import { useNavigate } from 'react-router-dom'
import { User, Phone, Mail, ShieldCheck, Monitor, Building2, LogOut } from 'lucide-react'
import { useAuthStore } from '@/store/authStore'
import { useDialogs } from '@/components/ui/DialogProvider'

const formatPhone = (n?: string) =>
  n && n.length === 10 ? `+1 (${n.slice(0, 3)}) ${n.slice(3, 6)}-${n.slice(6)}` : (n ?? '—')

const roleLabel = (role?: string) =>
  role ? role.split('_').map(w => w.charAt(0) + w.slice(1).toLowerCase()).join(' ') : '—'

function Row({ icon: Icon, label, value }: { icon: typeof User; label: string; value: string }) {
  return (
    <div className="flex items-center gap-3 px-4 py-3">
      <div className="w-8 h-8 rounded-lg bg-gray-50 border border-gray-100 flex items-center justify-center shrink-0">
        <Icon size={13} className="text-gray-400" />
      </div>
      <div className="min-w-0">
        <p className="text-xs text-gray-400">{label}</p>
        <p className="text-sm font-medium text-gray-800 truncate">{value}</p>
      </div>
    </div>
  )
}

export function SASettingsPage() {
  const { user, logout } = useAuthStore()
  const navigate = useNavigate()
  const dialogs = useDialogs()

  async function handleSignOut() {
    const ok = await dialogs.confirm({
      title: 'Sign out',
      message: 'You’ll be returned to the sign-in screen.',
      confirmLabel: 'Sign out',
    })
    if (!ok) return
    logout()
    navigate('/login', { replace: true })
  }

  return (
    <div className="p-6 space-y-5">
      <div>
        <h1 className="text-xl font-bold text-gray-900">Settings</h1>
        <p className="text-sm text-gray-400 mt-0.5">Your account and session</p>
      </div>

      {/* Account — read-only; super-admin profile is managed in the backend, not here */}
      <div className="bg-white rounded-xl border border-gray-100 overflow-hidden">
        <div className="flex items-center justify-between px-4 py-3 border-b border-gray-50">
          <span className="text-sm font-semibold text-gray-700">Your Account</span>
          <span className="text-[11px] text-gray-400 uppercase tracking-wide">Read-only</span>
        </div>
        <div className="divide-y divide-gray-50">
          <Row icon={User} label="Name" value={user?.fullName ?? '—'} />
          <Row icon={Phone} label="Mobile" value={formatPhone(user?.mobileNumber)} />
          <Row icon={Mail} label="Email" value={user?.email ?? '—'} />
          <Row icon={ShieldCheck} label="Role" value={roleLabel(user?.role)} />
        </div>
      </div>

      {/* Session — informational */}
      <div className="bg-white rounded-xl border border-gray-100 overflow-hidden">
        <div className="px-4 py-3 border-b border-gray-50">
          <span className="text-sm font-semibold text-gray-700">Session</span>
        </div>
        <div className="divide-y divide-gray-50">
          <Row icon={Monitor} label="Signed in via" value="Web console" />
          <Row icon={Building2} label="Operated by" value="M&M Technologies" />
        </div>
        <div className="px-4 py-3 border-t border-gray-50">
          <button
            onClick={handleSignOut}
            className="flex items-center gap-2 px-3 py-2 text-sm font-medium text-red-600 rounded-lg border border-red-200 hover:bg-red-50 transition-colors"
          >
            <LogOut size={14} />
            Sign out
          </button>
        </div>
      </div>
    </div>
  )
}
