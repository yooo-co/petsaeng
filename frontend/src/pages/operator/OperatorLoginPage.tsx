import { useState, type SubmitEvent } from 'react'
import { useNavigate } from 'react-router'
import { Building2 } from 'lucide-react'
import { operatorLogin } from '../../api/operatorAuth'
import SiteFooter from '../../components/SiteFooter'
import { operatorHome } from './operatorHome'
import styles from './OperatorAuth.module.scss'

/** 운영자 로그인. 회원 로그인(이메일)과 달리 최고 관리자가 만들어 준 아이디로 들어온다. */
export function Component() {
  const navigate = useNavigate()
  const [loginId, setLoginId] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: SubmitEvent) {
    event.preventDefault()
    if (submitting) return
    setSubmitting(true)
    setError('')
    try {
      const me = await operatorLogin(loginId.trim(), password)
      navigate(operatorHome(me), { replace: true })
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '로그인하지 못했어요.')
      setSubmitting(false)
    }
  }

  return (
    <main className={styles.page}>
      <form className={styles.card} onSubmit={submit}>
        <p className={styles.brand}><Building2 size={20} aria-hidden="true" /> 펫생 운영자 콘솔</p>
        <h1>운영자 로그인</h1>
        <label>아이디
          <input value={loginId} onChange={(event) => setLoginId(event.target.value)} required maxLength={30}
            autoComplete="username" autoCapitalize="none" spellCheck={false} autoFocus />
        </label>
        <label>비밀번호
          <input type="password" value={password} onChange={(event) => setPassword(event.target.value)} required
            maxLength={128} autoComplete="current-password" />
        </label>
        {error && <p className={styles.error} role="alert">{error}</p>}
        <button type="submit" disabled={submitting}>{submitting ? '로그인 중' : '로그인'}</button>
        <p className={styles.help}>운영자 계정은 최고 관리자가 만들어 줘요. 비밀번호를 잊었다면 최고 관리자에게 임시 비밀번호를 요청해 주세요.</p>
      </form>
      <SiteFooter />
    </main>
  )
}
