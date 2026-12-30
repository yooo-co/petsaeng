import { apiFetch, WithdrawnAccount } from './http'

/** 본인확인 시간이 지났거나 이미 써서 다시 본인확인해야 할 때 */
export class VerificationExpired extends Error {
  constructor() {
    super('본인확인 시간이 만료됐어요. 다시 본인확인해 주세요.')
  }
}

/** hasPassword가 false면 소셜로만 가입해 비밀번호가 없는 계정이다. */
export type FoundAccount = { email: string; hasPassword: boolean; socialProviders: string[] }

/** 본인확인을 마친 뒤 부른다. 가입한 계정이 없으면 null */
export async function findAccount(): Promise<FoundAccount | null> {
  const response = await apiFetch('/api/account-recovery/account', { method: 'POST' })
  if (response.status === 404) return null
  if (response.status === 410) throw new WithdrawnAccount()
  if (response.status === 428) throw new VerificationExpired()
  if (!response.ok) throw new Error('계정을 찾을 수 없어요. 잠시 후 다시 시도해 주세요.')
  return response.json()
}

/** findAccount로 찾은 계정의 비밀번호를 바꾼다. 10분 안에 한 번만 할 수 있다. */
export async function resetPassword(newPassword: string) {
  const response = await apiFetch('/api/account-recovery/password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ newPassword }),
  })
  if (response.status === 428) throw new VerificationExpired()
  if (response.status === 400) throw new Error('비밀번호는 8자 이상 128자 이하로 입력해 주세요.')
  if (!response.ok) throw new Error('비밀번호를 바꾸지 못했어요. 잠시 후 다시 시도해 주세요.')
}
