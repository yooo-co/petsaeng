import { Link, useNavigate, useSearchParams } from 'react-router'
import { useState } from 'react'
import type { SubmitEvent } from 'react'
import { isLinkPage, rememberLink, takeLinkPath } from '../../api/petNotebook'
import { rememberLoginId, rememberedLoginId } from '../../api/rememberedLogin'
import { getMemberProfile, login, memberHome } from '../../api/session'
import { SocialLoginNotReady, startSocialLogin } from '../../api/socialLogin'
import AccountLayout from './AccountLayout'
import PasswordField from './PasswordField'
import TrialStart from './TrialStart'
import { socialProviders } from './socialProviders'
import WithdrawnNotice from './WithdrawnNotice'
import styles from './LoginPage.module.scss'

export default function LoginPage() {
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const next = params.get('next')
  const [message, setMessage] = useState('')
  const [withdrawn, setWithdrawn] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [savedId] = useState(rememberedLoginId)

  async function handleSubmit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting) return

    const form = new FormData(event.currentTarget)
    setSubmitting(true)
    setMessage('')
    setWithdrawn(false)
    try {
      const response = await login(form.get('email'), form.get('password'))
      if (response.ok) {
        rememberLoginId(form.get('remember') ? String(form.get('email') ?? '').trim() : null)
        rememberLink(next, window.location.hash)
        const invitePath = takeLinkPath()
        if (invitePath) {
          navigate(invitePath)
          return
        }
        const profile = await getMemberProfile()
        if (!profile) throw new Error('로그인 세션이 없어요.')
        navigate(memberHome(profile))
      } else if (response.status === 410) {
        setWithdrawn(true)
      } else {
        setMessage(response.status === 401
          ? '이메일 또는 비밀번호를 확인해 주세요. 간편 로그인으로 가입했다면 아래 버튼으로 로그인해 주세요.'
          : '로그인할 수 없어요. 잠시 후 다시 시도해 주세요.')
      }
    } catch {
      setMessage('로그인 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleSocialLogin({ id, name }: typeof socialProviders[number]) {
    setMessage('')
    rememberLink(next, window.location.hash)
    try {
      await startSocialLogin(id)
    } catch (error) {
      if (error instanceof SocialLoginNotReady) setMessage(`${name} 로그인은 준비 중이에요.`)
      else setMessage(error instanceof TypeError || !(error instanceof Error)
        ? '로그인 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.' : error.message)
    }
  }

  return (
    <AccountLayout title="로그인" lead={!isLinkPage(next) && <TrialStart />}>
      <form className={styles.form} onSubmit={handleSubmit} onChange={() => {
        setMessage('')
        setWithdrawn(false)
      }}>
        <div className={styles.field}>
          <label htmlFor="login-email">이메일</label>
          <input
            id="login-email"
            name="email"
            type="email"
            autoComplete="username"
            placeholder="name@example.com"
            defaultValue={savedId}
            required
          />
        </div>
        <PasswordField
          id="login-password"
          name="password"
          label="비밀번호"
          autoComplete="current-password"
          placeholder="비밀번호 입력"
        />
        <label className={styles.remember}>
          <input type="checkbox" name="remember" defaultChecked={!!savedId} />
          아이디 기억하기
        </label>
        <button className={styles.submit} type="submit" disabled={submitting}>
          {submitting ? '로그인 중' : '로그인'}
        </button>
        {withdrawn && <WithdrawnNotice />}
      </form>
      <nav className={styles.accountLinks} aria-label="계정 메뉴">
        <Link to="/find-account">아이디 찾기</Link>
        <Link to="/reset-password">비밀번호 찾기</Link>
        <Link to={isLinkPage(next) ? '/signup?type=guardian' : '/signup'}
          onClick={() => {
            rememberLink(next, window.location.hash)
          }}>회원가입</Link>
      </nav>
      <div className={styles.divider} id="social-login-title">간편 로그인</div>
      <div className={styles.social} role="group" aria-labelledby="social-login-title">
        {socialProviders.map((provider) => (
          <button
            className={styles.socialButton}
            data-provider={provider.id}
            key={provider.id}
            type="button"
            onClick={() => void handleSocialLogin(provider)}
          >
            <img className={styles.socialLogo} src={provider.logo} alt="" />
            {provider.label}
          </button>
        ))}
      </div>
      <p className={styles.message} role="status">{message}</p>
    </AccountLayout>
  )
}
