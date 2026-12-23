import { apiError, apiFetch } from './http'

export type TrialRole = 'guardian' | 'hospital' | 'operator'

export const trialRoles: { role: TrialRole; label: string; hint: string; home: string }[] = [
  { role: 'guardian', label: '보호자', hint: '수첩·AI 질문·예약', home: '/home' },
  { role: 'hospital', label: '동물병원', hint: '예약·휴진 관리', home: '/business' },
  { role: 'operator', label: '운영자', hint: '가입 심사 보기', home: '/operator' },
]

/** 지금 체험 중인 역할. 체험 계정이 아니면 null */
export async function getTrialRole(signal?: AbortSignal): Promise<TrialRole | null> {
  const response = await apiFetch('/api/trial', { cache: 'no-store', signal })
  if (!response.ok) return null
  return (await response.json()).role
}

export async function startTrial(role: TrialRole) {
  const response = await apiFetch('/api/trial/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ role }),
  })
  if (!response.ok) throw await apiError(response, '체험을 시작하지 못했어요. 잠시 후 다시 시도해 주세요.')
}
