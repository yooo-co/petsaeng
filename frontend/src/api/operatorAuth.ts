import { apiFetch } from './http'

export type OperatorPermission = 'business_review' | 'place_info' | 'operator_admin'

export const operatorPermissions: { code: OperatorPermission; label: string; path: string }[] = [
  { code: 'business_review', label: '업체 등록 심사', path: '/operator' },
  { code: 'place_info', label: '업체 운영 정보', path: '/operator/places' },
  { code: 'operator_admin', label: '운영자 관리', path: '/operator/accounts' },
]

/** 내가 다른 운영자에게 줄 수 있는 권한. 운영자 관리 권한은 최고 관리자만 준다(서버도 같은 규칙으로 막는다) */
export function grantablePermissions(me: OperatorMe): OperatorPermission[] {
  if (me.superAdmin) return operatorPermissions.map((item) => item.code)
  return me.permissions.filter((code) => code !== 'operator_admin')
}

export type OperatorMe = {
  id: string
  loginId: string
  name: string
  superAdmin: boolean
  /** 쓸 수 있는 메뉴. 임시 비밀번호를 아직 안 바꿨으면 비어 있다 */
  permissions: OperatorPermission[]
  mustChangePassword: boolean
}

/** 회사에서 쓰는 운영자 정보. 모두 선택. 휴대폰은 숫자만 온다 */
export type OperatorProfile = {
  email: string | null
  phone: string | null
  department: string | null
  /** 직급: 사원, 대리, 과장… */
  jobGrade: string | null
  /** 직책: 팀장, 파트장… */
  jobTitle: string | null
}

export const emptyProfile: OperatorProfile = { email: null, phone: null, department: null, jobGrade: null, jobTitle: null }

/** 01012345678 → 010-1234-5678. 입력 중인 값도 자릿수에 맞춰 나눈다 */
export function formatPhone(value: string | null) {
  const digits = (value ?? '').replace(/\D/g, '').slice(0, 11)
  if (digits.length < 4) return digits
  if (digits.length < 8) return `${digits.slice(0, 3)}-${digits.slice(3)}`
  const middle = digits.length === 11 ? 4 : 3
  return `${digits.slice(0, 3)}-${digits.slice(3, 3 + middle)}-${digits.slice(3 + middle)}`
}

export type OperatorAccount = {
  id: string
  loginId: string
  name: string
  profile: OperatorProfile
  superAdmin: boolean
  permissions: OperatorPermission[]
  active: boolean
  mustChangePassword: boolean
  createdAt: string
  lastLoginAt: string | null
  /** 지금 로그인한 사람이 이 계정에 할 수 있는 일 */
  access: {
    editProfile: boolean
    /** 권한·사용 여부 */
    changeAccess: boolean
    resetPassword: boolean
    delete: boolean
  }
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
  loginId: string; name: string; profile: OperatorProfile; permissions: OperatorPermission[]; temporaryPassword: string
}) {
  return send<OperatorAccount>('/api/operator/accounts', 'POST', account, '운영자를 만들지 못했어요.')
}

export function updateOperatorAccount(id: string, change: {
  name: string; profile: OperatorProfile; permissions: OperatorPermission[]; active: boolean
}) {
  return send<OperatorAccount>(`/api/operator/accounts/${id}`, 'PATCH', change, '저장하지 못했어요.')
}

export async function deleteOperatorAccount(id: string) {
  const response = await apiFetch(`/api/operator/accounts/${id}`, { method: 'DELETE' })
  if (!response.ok) throw await failure(response, '삭제하지 못했어요.')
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
