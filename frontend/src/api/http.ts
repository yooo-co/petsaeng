const csrfCookie = 'XSRF-TOKEN'
const csrfHeader = 'X-XSRF-TOKEN'
const safeMethods = new Set(['GET', 'HEAD', 'OPTIONS', 'TRACE'])

function readCsrfToken() {
  const entry = document.cookie.split('; ').find((cookie) => cookie.startsWith(`${csrfCookie}=`))
  return entry ? decodeURIComponent(entry.slice(csrfCookie.length + 1)) : null
}

async function csrfToken() {
  const existing = readCsrfToken()
  if (existing) return existing
  await fetch('/api/csrf', { cache: 'no-store' })
  return readCsrfToken()
}

/**
 * 백엔드 API 호출. 상태를 바꾸는 요청(POST 등)에는 Spring Security가 요구하는
 * CSRF 토큰을 X-XSRF-TOKEN 헤더로 붙인다. 토큰 쿠키가 없으면 먼저 /api/csrf에서 받는다.
 */
export async function apiFetch(input: string, init: RequestInit = {}) {
  const method = (init.method ?? 'GET').toUpperCase()
  if (safeMethods.has(method)) return fetch(input, init)

  const headers = new Headers(init.headers)
  const token = await csrfToken()
  if (token) headers.set(csrfHeader, token)
  return fetch(input, { ...init, headers })
}
