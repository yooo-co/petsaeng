type CsrfToken = { headerName: string; token: string }

const safeMethods = new Set(['GET', 'HEAD', 'OPTIONS', 'TRACE'])
/** 서버가 CSRF 토큰 때문에 요청을 거절했을 때만 붙이는 헤더 */
const csrfRejectedHeader = 'X-CSRF-Rejected'

/** 로그인·로그아웃처럼 세션이 바뀌는 요청 */
const sessionChanges = new Set(['/api/login', '/api/logout', '/api/trial/login',
  '/api/social-login/complete', '/api/social-login/finish', '/api/me/withdrawal', '/api/account-recovery/restore'])
/** 체험 계정이라 막힌 요청에 서버가 붙이는 헤더. 어느 화면에서든 이유를 알려 주도록 이벤트로 보낸다(TrialBar가 받는다). */
const trialBlockedHeader = 'X-Trial-Blocked'
export const trialBlockedEvent = 'petsaeng:trial-blocked'

let csrf: CsrfToken | null = null

async function loadCsrfToken() {
  const response = await fetch('/api/csrf', { cache: 'no-store' })
  csrf = response.ok ? await response.json() : null
  return csrf
}

function send(input: string, init: RequestInit, token: CsrfToken | null) {
  const headers = new Headers(init.headers)
  if (token) headers.set(token.headerName, token.token)
  return fetch(input, { ...init, headers })
}

/**
 * 백엔드 API 호출. 상태를 바꾸는 요청(POST 등)에는 Spring Security가 요구하는 CSRF 토큰을 붙인다.
 * 토큰은 세션에 묶여 있어서 로그인·로그아웃 뒤에는 바뀐다. 서버가 토큰 때문에 거절하면
 * 새 토큰을 받아 한 번만 다시 보낸다. 거절된 요청은 서버에서 처리되지 않았으므로 다시 보내도 안전하다.
 */
/** 서버가 {"message": "..."}로 알려 준 이유를 그대로 화면에 보여 줄 때 쓰는 오류 */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

/** 실패한 응답을 ApiError로 바꾼다. 본문에 message가 없으면 fallback 문구를 쓴다. */
export async function apiError(response: Response, fallback: string) {
  let message = fallback
  try {
    const body = await response.json()
    if (typeof body?.message === 'string' && body.message) message = body.message
  } catch { /* 본문이 없으면 기본 문구 */ }
  return new ApiError(response.status, message)
}

/** 탈퇴하고 보관 중인 계정이라 로그인할 수 없을 때(410). 화면은 복구로 안내한다(WithdrawnNotice). */
export class WithdrawnAccount extends Error {}

export async function apiFetch(input: string, init: RequestInit = {}) {
  const method = (init.method ?? 'GET').toUpperCase()
  if (safeMethods.has(method)) return fetch(input, init)

  let response = await send(input, init, csrf ?? await loadCsrfToken())
  if (response.status === 403 && response.headers.get(csrfRejectedHeader) === 'true') {
    response = await send(input, init, await loadCsrfToken())
  }
  if (response.headers.get(trialBlockedHeader) === 'true') {
    const { message } = await apiError(response.clone(), '체험 계정에서는 할 수 없어요.')
    window.dispatchEvent(new CustomEvent(trialBlockedEvent, { detail: message }))
  }
  if (response.ok && sessionChanges.has(input)) {
    // 세션이 바뀌었으니 다음 요청 때 새 토큰을 받는다.
    csrf = null
  }
  return response
}
