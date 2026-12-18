import type { HospitalChoice } from './HospitalPicker'

/**
 * 휴대폰 본인확인이 다른 페이지로 갔다가 돌아오는 방식(주로 모바일)일 때 입력한 내용을 잃지 않게
 * 잠깐 sessionStorage에 둔다. 비밀번호와 사업자등록증 파일은 담지 않는다.
 */
const storageKey = 'petsaeng.signupDraft'
const skipped = new Set(['password', 'passwordConfirmation', 'businessRegistration', 'placeChoice', 'businessCategories'])

export type SignupDraft = {
  fields: Record<string, string>
  category: string
  hospital: HospitalChoice
  businessVerified: boolean
}

export function saveSignupDraft(form: HTMLFormElement, state: Omit<SignupDraft, 'fields'>) {
  const fields: Record<string, string> = {}
  for (const [name, value] of new FormData(form)) {
    if (!skipped.has(name) && typeof value === 'string') fields[name] = value
  }
  try {
    sessionStorage.setItem(storageKey, JSON.stringify({ fields, ...state }))
  } catch {
    // 저장소를 못 쓰면 돌아왔을 때 다시 입력하면 된다.
  }
}

/** 본인확인에서 돌아온 경우에만 읽는다. 지우는 건 clearSignupDraft로 따로 한다. */
export function peekSignupDraft(): SignupDraft | null {
  const params = new URLSearchParams(window.location.search)
  if (!params.has('identityVerificationId') && !params.has('code')) return null
  try {
    const raw = sessionStorage.getItem(storageKey)
    return raw ? JSON.parse(raw) as SignupDraft : null
  } catch {
    return null
  }
}

export function clearSignupDraft() {
  try {
    sessionStorage.removeItem(storageKey)
  } catch {
    // 무시
  }
}
