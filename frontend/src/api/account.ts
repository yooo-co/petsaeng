import { apiError, apiFetch } from './http'

/** 내 로그인 계정. 휴대폰 번호는 본인확인한 번호라 보여 주기만 한다. hasPassword가 false면 소셜로만 가입한 계정이다. */
export type Account = {
  email: string
  name: string
  phoneNumber: string
  hasPassword: boolean
  socialProviders: string[]
}

export async function getAccount(signal: AbortSignal): Promise<Account> {
  const response = await apiFetch('/api/me/account', { signal, cache: 'no-store' })
  if (!response.ok) throw await apiError(response, '계정 정보를 불러오지 못했어요.')
  return response.json()
}

async function post(path: string, body: object, fallback: string) {
  const response = await apiFetch(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!response.ok) throw await apiError(response, fallback)
  return response
}

export async function changePassword(currentPassword: string, newPassword: string) {
  await post('/api/me/account/password', { currentPassword, newPassword }, '비밀번호를 바꾸지 못했어요.')
}

/** 본인확인을 마친 뒤 부른다. 본인확인한 번호로 바꾸고 바뀐 계정을 돌려준다. */
export async function changePhone(): Promise<Account> {
  const response = await post('/api/me/account/phone', {}, '휴대폰 번호를 바꾸지 못했어요. 다시 본인확인해 주세요.')
  return response.json()
}

/** 01012345678 → 010-1234-5678 */
export function formatPhone(value: string) {
  const digits = value.replace(/\D/g, '')
  if (digits.length === 11) return `${digits.slice(0, 3)}-${digits.slice(3, 7)}-${digits.slice(7)}`
  if (digits.length === 10) return `${digits.slice(0, 3)}-${digits.slice(3, 6)}-${digits.slice(6)}`
  return value
}
