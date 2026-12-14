import { apiFetch } from './http'
type BusinessApplication = {
  businessNumber: string
  name: string
  status: string
  rejectionReason: string | null
}

export async function getBusinessApplications(signal: AbortSignal): Promise<BusinessApplication[] | null> {
  const response = await apiFetch('/api/me/business-applications', { cache: 'no-store', signal })
  if (response.status === 401) return null
  if (!response.ok) throw new Error('신청 내역을 불러올 수 없어요.')
  return response.json()
}

export type { BusinessApplication }

export const applicationStatusLabels: Record<string, string> = {
  pending_review: '확인 중',
  approved: '승인 완료',
  rejected: '반려',
  canceled: '취소됨',
}

export const businessCategories = [
  ['hospital', '동물병원'],
  ['grooming', '반려동물 미용실'],
  ['daycare', '펫유치원'],
  ['hotel', '펫호텔'],
  ['shop', '반려동물 용품점'],
  ['other', '기타'],
] as const

export async function logout() {
  const response = await apiFetch('/api/logout', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: '{}',
  })
  if (!response.ok) throw new Error('로그아웃할 수 없어요.')
}
