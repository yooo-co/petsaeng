import { Link } from 'react-router'
import { useState } from 'react'
import type { SubmitEvent } from 'react'
import AccountLayout from './AccountLayout'
import styles from './LoginPage.module.scss'

const accountActions = {
  'find-account': '아이디 찾기',
  'reset-password': '비밀번호 재설정',
}

type AccountAction = keyof typeof accountActions

export default function AccountPage({ action }: { action: AccountAction }) {
  const [message, setMessage] = useState('')

  function requestVerification(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    setMessage('휴대폰 인증을 준비 중이에요. 인증번호는 아직 발송되지 않아요.')
  }

  return (
    <AccountLayout title={accountActions[action]}>
      <form className={styles.form} onSubmit={requestVerification} onChange={() => setMessage('')}>
        {action !== 'find-account' && (
          <div className={styles.field}>
            <label htmlFor="account-email">이메일</label>
            <input id="account-email" name="email" type="email" autoComplete="username" required />
          </div>
        )}
        <div className={styles.field}>
          <label htmlFor="account-phone">휴대폰 번호</label>
          <input id="account-phone" name="phone" type="tel" autoComplete="tel" required />
        </div>
        <button className={styles.submit} type="submit">인증번호 요청</button>
      </form>
      <p className={styles.message} role="status">{message}</p>
      <nav className={styles.accountLinks} aria-label="계정 메뉴">
        <Link to="/">로그인으로 돌아가기</Link>
        {action === 'reset-password' && <Link to="/find-account">아이디 찾기</Link>}
      </nav>
    </AccountLayout>
  )
}
