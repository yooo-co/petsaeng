import { apiFetch } from './http'
export type MemberProfile = {
  name: string
  hasBusinessApplication: boolean
  hasApprovedBusiness: boolean
}

export function login(email: FormDataEntryValue | null, password: FormDataEntryValue | null) {
  return apiFetch('/api/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password }),
  })
}

export async function getMemberProfile(signal?: AbortSignal): Promise<MemberProfile | null> {
  const response = await apiFetch('/api/me', { cache: 'no-store', signal })
  if (response.status === 401) return null
  if (!response.ok) throw new Error('회원 정보를 불러올 수 없어요.')
  return response.json()
}

export function memberHome(profile: MemberProfile) {
  return businessHome(profile.hasBusinessApplication, profile.hasApprovedBusiness)
}

export function businessHome(hasApplication: boolean, isApproved: boolean) {
  if (isApproved) return '/business'
  return hasApplication ? '/account/business-applications' : '/home'
}
