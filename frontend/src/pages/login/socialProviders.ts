import googleLogo from '../../assets/social/google.svg'
import kakaoLogo from '../../assets/social/kakao.svg'
import naverLogo from '../../assets/social/naver.png'
import type { SocialProviderId } from '../../api/socialLogin'

/** loginId가 없는 업체는 아직 연결하지 않아 버튼을 누르면 준비 중이라고 알린다. */
type SocialProvider = { id: string; name: string; label: string; logo: string; loginId?: SocialProviderId }

export const socialProviders: SocialProvider[] = [
  { id: 'kakao', name: '카카오', label: '카카오 로그인', logo: kakaoLogo, loginId: 'kakao' },
  { id: 'google', name: '구글', label: '구글 로그인', logo: googleLogo },
  { id: 'naver', name: '네이버', label: '네이버 로그인', logo: naverLogo, loginId: 'naver' },
]

/** kakao → 카카오 */
export const socialName = (id: string) => socialProviders.find((provider) => provider.id === id)?.name ?? id
