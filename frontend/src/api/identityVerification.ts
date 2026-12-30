import { requestIdentityVerification } from '@portone/browser-sdk/v2'
import { apiFetch } from './http'

type VerifiedProfile = {
  name: string | null
  birthDate: string | null
  phoneNumber: string | null
}

export type VerificationOutcome = {
  verified: boolean
  profile: VerifiedProfile
  warning?: string
}

const missingFieldLabels = new Map([
  ['ci', '본인 식별값(CI)'],
  ['name', '이름'],
  ['birthDate', '생년월일'],
  ['phoneNumber', '휴대폰 번호'],
])

type VerificationStart = {
  storeId: string
  channelKey: string
  identityVerificationId: string
}

async function postVerification(path: string, body: object) {
  const response = await apiFetch(`/api/identity-verifications/${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })

  if (response.status === 503) {
    throw new Error('본인확인 설정이 아직 연결되지 않았어요.')
  }

  return response
}

export async function completeVerification(identityVerificationId: string): Promise<VerificationOutcome> {
  const response = await postVerification('complete', { identityVerificationId })
  const result = await response.json().catch(() => null)
  if (response.ok && result?.verified && result.profile) {
    return { verified: true, profile: result.profile }
  }

  if (
    response.status === 422 && result?.profile
    && (result.code === 'CI_UNAVAILABLE' || result.code === 'PROFILE_INCOMPLETE')
  ) {
    const fields: unknown[] = Array.isArray(result.missingFields) ? result.missingFields : []
    const labels = fields
      .map((field) => typeof field === 'string' ? missingFieldLabels.get(field) : undefined)
      .filter(Boolean)
    const missing = labels.length ? `제공되지 않은 항목은 ${labels.join(', ')}이에요. ` : ''
    return {
      verified: false,
      profile: result.profile,
      warning: `${missing}가입을 계속하려면 다른 인증 수단으로 다시 본인확인해 주세요.`,
    }
  }

  throw new Error('본인확인 결과를 확인할 수 없어요. 다시 시도해 주세요.')
}

/**
 * 모바일 본인확인은 화면으로 돌아오며 주소에 결과를 붙여 준다. 주소에서 지우고 결과를 돌려준다.
 * 돌아온 것이 아니면 null, 마치지 못했으면 id가 null이다.
 */
export function takeVerificationReturn(): { id: string | null } | null {
  const location = new URL(window.location.href)
  const id = location.searchParams.get('identityVerificationId')
  const failed = location.searchParams.has('code')
  if (!id && !failed) return null
  for (const key of ['identityVerificationId', 'code', 'message', 'pgCode', 'pgMessage', 'txId']) {
    location.searchParams.delete(key)
  }
  window.history.replaceState(window.history.state, '', location)
  return { id: failed ? null : id }
}

export async function startIdentityVerification(redirectUrl: string) {
  const response = await postVerification('start', {})
  if (!response.ok) {
    throw new Error('본인확인을 시작할 수 없어요. 다시 시도해 주세요.')
  }
  const request: VerificationStart = await response.json()
  const result = await requestIdentityVerification({
    ...request,
    redirectUrl,
    bypass: {
      inicisUnified: { flgFixedUser: 'N', FRGNDInfo: 'N' },
    },
  })

  if (!result || result.code !== undefined) {
    throw new Error('본인확인을 완료하지 못했어요. 다시 시도해 주세요.')
  }

  return completeVerification(request.identityVerificationId)
}
