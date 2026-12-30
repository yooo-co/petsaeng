import { Link, useNavigate } from 'react-router'
import { useEffect, useRef, useState } from 'react'
import { takeLinkPath } from '../../api/petNotebook'
import { WithdrawnAccount } from '../../api/http'
import { getMemberProfile, memberHome } from '../../api/session'
import { completeSocialLogin } from '../../api/socialLogin'
import AccountLayout from './AccountLayout'
import SocialLoading from './SocialLoading'
import WithdrawnNotice from './WithdrawnNotice'
import styles from './LoginPage.module.scss'

/** 소셜 업체에서 로그인하고 돌아오는 화면(/login/kakao 등). 결과를 처리하고 바로 다음 화면으로 보낸다. */
export function Component() {
  const navigate = useNavigate()
  const [message, setMessage] = useState('')
  const [withdrawn, setWithdrawn] = useState(false)
  const handled = useRef(false)

  async function signIn(code: string, state: string) {
    try {
      if (!await completeSocialLogin(code, state)) {
        navigate('/signup/social', { replace: true })
        return
      }
      const linkPath = takeLinkPath()
      const profile = linkPath ? null : await getMemberProfile()
      if (!linkPath && !profile) throw new Error('로그인하지 못했어요. 다시 시도해 주세요.')
      navigate(linkPath ?? memberHome(profile!), { replace: true })
    } catch (error) {
      if (error instanceof WithdrawnAccount) setWithdrawn(true)
      else setMessage(error instanceof TypeError || !(error instanceof Error)
        ? '로그인 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.' : error.message)
    }
  }

  // 코드는 한 번만 쓸 수 있다. 주소에서 지우고 한 번만 처리한다.
  useEffect(() => {
    if (handled.current) return
    handled.current = true
    const { search, pathname } = window.location
    if (!search) {
      queueMicrotask(() => navigate('/', { replace: true }))
      return
    }
    const params = new URLSearchParams(search)
    window.history.replaceState(window.history.state, '', pathname)
    const code = params.get('code')
    const state = params.get('state')
    queueMicrotask(() => {
      if (code && state) void signIn(code, state)
      else setMessage(params.get('error') === 'access_denied'
        ? '간편 로그인을 취소했어요.' : '간편 로그인을 완료하지 못했어요. 다시 시도해 주세요.')
    })
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  if (!message && !withdrawn) return <SocialLoading />

  return (
    <AccountLayout title="간편 로그인">
      {withdrawn ? <WithdrawnNotice /> : <p className={styles.verificationHint} role="alert">{message}</p>}
      <nav className={styles.accountLinks} aria-label="계정 메뉴">
        <Link to="/" replace>로그인으로 돌아가기</Link>
      </nav>
    </AccountLayout>
  )
}
