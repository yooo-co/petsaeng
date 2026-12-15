import { apiFetch } from './http'

export type OperatorPermission = 'business_review' | 'place_info'

export const operatorPermissions: { code: OperatorPermission; label: string; path: string }[] = [
  { code: 'business_review', label: '업체 등록 심사', path: '/operator' },
  { code: 'place_info', label: '업체 운영 정보', path: '/operator/places' },
]

export type OperatorMe = {
  id: string
  loginId: string
  name: string
  superAdmin: boolean
  /** 쓸 수 있는 메뉴. 임시 비밀번호를 아직 안 바꿨으면 비어 있다 */
  permissions: OperatorPermission[]
  mustChangePassword: boolean
}

export type OperatorAccount = {
  id: string
  loginId: string
  name: string
  superAdmin: boolean
  permissions: OperatorPermission[]
  active: boolean
  mustChangePassword: boolean
  createdAt: string
  lastLoginAt: string | null
}

/** 서버가 {"message": "..."}로 알려 준 이유를 그대로 화면에 보여 준다. */
export class OperatorApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function failure(response: Response, fallback: string) {
  let message = fallback
  try {
    const body = await response.json()
    if (typeof body?.message === 'string' && body.message) message = body.message
  } catch { /* 본문이 없으면 기본 문구 */ }
  return new OperatorApiError(response.status, message)
}

async function send<T>(path: string, method: string, body: unknown, fallback: string): Promise<T> {
  const response = await apiFetch(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!response.ok) throw await failure(response, fallback)
  return response.json()
}

export async function operatorLogin(loginId: string, password: string): Promise<OperatorMe> {
  const response = await apiFetch('/api/operator/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ loginId, password }),
  })
  if (response.status === 401) throw new OperatorApiError(401, '아이디나 비밀번호가 맞지 않아요.')
  if (!response.ok) throw await failure(response, '로그인하지 못했어요. 잠시 후 다시 시도해 주세요.')
  return response.json()
}

/** 로그인하지 않았으면 null */
export async function getOperatorMe(signal: AbortSignal): Promise<OperatorMe | null> {
  const response = await apiFetch('/api/operator/me', { signal, cache: 'no-store' })
  if (response.status === 401 || response.status === 403) return null
  if (!response.ok) throw await failure(response, '운영자 정보를 불러오지 못했어요.')
  return response.json()
}

export function changeOperatorPassword(currentPassword: string, newPassword: string) {
  return send<OperatorMe>('/api/operator/password', 'POST', { currentPassword, newPassword },
    '비밀번호를 바꾸지 못했어요.')
}

export async function getOperatorAccounts(signal: AbortSignal): Promise<OperatorAccount[]> {
  const response = await apiFetch('/api/operator/accounts', { signal, cache: 'no-store' })
  if (!response.ok) throw await failure(response, '운영자 목록을 불러오지 못했어요.')
  return response.json()
}

export function createOperatorAccount(account: {
  loginId: string; name: string; permissions: OperatorPermission[]; temporaryPassword: string
}) {
  return send<OperatorAccount>('/api/operator/accounts', 'POST', account, '운영자를 만들지 못했어요.')
}

export function updateOperatorAccount(id: string, change: {
  name: string; permissions: OperatorPermission[]; active: boolean
}) {
  return send<OperatorAccount>(`/api/operator/accounts/${id}`, 'PATCH', change, '저장하지 못했어요.')
}

export function resetOperatorPassword(id: string, temporaryPassword: string) {
  return send<OperatorAccount>(`/api/operator/accounts/${id}/password-reset`, 'POST', { temporaryPassword },
    '임시 비밀번호를 정하지 못했어요.')
}

/** 읽기 쉬운 임시 비밀번호(헷갈리는 0/O, 1/l 제외). 브라우저 암호 난수로 만든다. */
export function temporaryPassword(length = 12) {
  const letters = 'abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'
  const values = crypto.getRandomValues(new Uint32Array(length))
  return Array.from(values, (value) => letters[value % letters.length]).join('')
}
