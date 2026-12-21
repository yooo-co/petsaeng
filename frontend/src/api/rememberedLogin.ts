/** 로그인 화면의 '아이디 기억하기'. 이메일만 쿠키에 30일 동안 둔다(비밀번호는 절대 두지 않는다). */
const cookieName = 'petsaeng_login_id'
const maxAgeSeconds = 60 * 60 * 24 * 30

export function rememberedLoginId() {
  const found = document.cookie.split('; ').find((part) => part.startsWith(`${cookieName}=`))
  if (!found) return ''
  try {
    return decodeURIComponent(found.slice(cookieName.length + 1))
  } catch {
    return ''
  }
}

export function rememberLoginId(email: string | null) {
  const secure = window.location.protocol === 'https:' ? '; Secure' : ''
  document.cookie = email
    ? `${cookieName}=${encodeURIComponent(email)}; Max-Age=${maxAgeSeconds}; Path=/; SameSite=Lax${secure}`
    : `${cookieName}=; Max-Age=0; Path=/; SameSite=Lax${secure}`
}
