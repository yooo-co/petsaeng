import { apiFetch, WithdrawnAccount } from './http'

export type SocialProviderId = 'kakao' | 'naver' | 'google'

/** 처음 보는 소셜 계정이라 가입을 마무리해야 할 때, 서버가 세션에 들고 있는 내용 */
export type PendingSignup = { provider: SocialProviderId; email: string | null }

/** linked: 이미 회원이라 그 계정에 연결함, created: 새로 가입함, email_*: 이메일을 (다시) 입력받아야 함 */
export type FinishResult =
  | { status: 'linked' | 'created' | 'email_taken'; email: string }
  | { status: 'email_required'; email: null }

/** 소셜 로그인부터 다시 해야 할 때 */
export class SocialLoginExpired extends Error {
  constructor() {
    super('간편 로그인 시간이 지났어요. 로그인 화면에서 다시 시작해 주세요.')
  }
}

function post(path: string, body: object) {
  return apiFetch(`/api/social-login/${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
}

/** 서버에 그 업체의 키가 없을 때. 키를 넣기 전(네이버 검수 전의 배포 사이트 등)에는 준비 중으로 보인다. */
export class SocialLoginNotReady extends Error {}

/** 소셜 업체의 로그인 화면으로 이동한다. 끝나면 /login/{업체}로 돌아온다(SocialLoginPage). */
export async function startSocialLogin(provider: SocialProviderId) {
  const response = await post('start', { provider, redirectUri: `${window.location.origin}/login/${provider}` })
  if (response.status === 503) throw new SocialLoginNotReady()
  if (!response.ok) throw new Error('간편 로그인을 시작할 수 없어요. 잠시 후 다시 시도해 주세요.')
  const { url }: { url: string } = await response.json()
  window.location.assign(url)
}

/** 돌아온 주소의 코드로 로그인한다. 처음 보는 계정이면 false(가입을 마무리해야 한다) */
export async function completeSocialLogin(code: string, state: string): Promise<boolean> {
  const response = await post('complete', { code, state })
  if (response.status === 400) throw new SocialLoginExpired()
  if (response.status === 410) throw new WithdrawnAccount()
  if (!response.ok) throw new Error('간편 로그인을 완료하지 못했어요. 다시 시도해 주세요.')
  const result: { signedIn: boolean } = await response.json()
  return result.signedIn
}

/** 마무리할 가입이 없거나 시간이 지났으면 null */
export async function getPendingSignup(signal: AbortSignal): Promise<PendingSignup | null> {
  const response = await apiFetch('/api/social-login/pending', { cache: 'no-store', signal })
  if (response.status === 404) return null
  if (!response.ok) throw new Error('가입 정보를 불러오지 못했어요. 잠시 후 다시 시도해 주세요.')
  return response.json()
}

/** 본인확인을 마친 뒤 부른다. linked나 created면 로그인까지 끝난 상태다. 본인확인 시간이 지났으면 null */
export async function finishSocialSignup(email?: string): Promise<FinishResult | null> {
  const response = await post('finish', { email })
  if (response.status === 410) throw new WithdrawnAccount()
  if (response.status === 412) throw new SocialLoginExpired()
  if (response.status === 428) return null
  if (response.status === 400) throw new Error('이메일 주소를 다시 확인해 주세요.')
  if (!response.ok) throw new Error('가입을 완료할 수 없어요. 잠시 후 다시 시도해 주세요.')
  return response.json()
}
