import { apiError, apiFetch } from './http'
import { VerificationExpired } from './accountRecovery'

export type WithdrawalInfo = {
  pets: { id: string; name: string; family: { id: string; name: string }[] }[]
  /** 탈퇴하면 취소되는 다가오는 예약 수 */
  upcoming: number
  /** 승인된 업체가 있으면 화면에서 탈퇴할 수 없다 */
  runsBusiness: boolean
  /** 탈퇴하면 지워지는, 승인되지 않은 업체 신청이 있는지 */
  businessApplication: boolean
  hasPassword: boolean
}

function post(path: string, body: object) {
  return apiFetch(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

/** 로그인하지 않았으면 null */
export async function getWithdrawalInfo(signal: AbortSignal): Promise<WithdrawalInfo | null> {
  const response = await apiFetch('/api/me/withdrawal', { signal, cache: 'no-store' })
  if (response.status === 401) return null
  if (!response.ok) throw await apiError(response, '탈퇴 정보를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.')
  return response.json()
}

/** 본인인지 다시 확인한다. 비밀번호가 없으면 휴대폰 본인확인을 마친 뒤 부른다. */
export async function verifyWithdrawal(password?: string) {
  const response = await post('/api/me/withdrawal/verify', { password: password ?? null })
  if (response.status === 428) throw new VerificationExpired()
  if (!response.ok) throw await apiError(response, '본인인지 확인하지 못했어요. 다시 시도해 주세요.')
}

/** 탈퇴하고 로그아웃한다. 복구할 수 있는 마지막 때를 돌려준다. */
export async function withdraw(handovers: { petId: string; memberId: string }[]): Promise<string> {
  const response = await post('/api/me/withdrawal', { handovers })
  if (response.status === 428) throw new VerificationExpired()
  if (!response.ok) throw await apiError(response, '탈퇴하지 못했어요. 잠시 후 다시 시도해 주세요.')
  const result: { restorableUntil: string } = await response.json()
  return result.restorableUntil
}

/** restored: 복구하고 로그인함, active: 탈퇴하지 않은 계정, none: 계정이 없거나 기간이 지남 */
export type RestoreResult = 'restored' | 'active' | 'none'

/** 본인확인을 마친 뒤 부른다. */
export async function restoreAccount(): Promise<RestoreResult> {
  const response = await post('/api/account-recovery/restore', {})
  if (response.status === 404) return 'none'
  if (response.status === 409) return 'active'
  if (response.status === 428) throw new VerificationExpired()
  if (!response.ok) throw new Error('계정을 복구하지 못했어요. 잠시 후 다시 시도해 주세요.')
  return 'restored'
}
