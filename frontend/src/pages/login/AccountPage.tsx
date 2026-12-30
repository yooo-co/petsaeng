import { Link } from 'react-router'
import { useEffect, useState } from 'react'
import type { SubmitEvent } from 'react'
import { findAccount, resetPassword, VerificationExpired } from '../../api/accountRecovery'
import type { FoundAccount } from '../../api/accountRecovery'
import { WithdrawnAccount } from '../../api/http'
import { completeVerification, startIdentityVerification } from '../../api/identityVerification'
import type { VerificationOutcome } from '../../api/identityVerification'
import AccountLayout from './AccountLayout'
import PasswordField from './PasswordField'
import { socialName } from './socialProviders'
import WithdrawnNotice from './WithdrawnNotice'
import styles from './LoginPage.module.scss'

const accountActions = {
  'find-account': '아이디 찾기',
  'reset-password': '비밀번호 재설정',
}

type AccountAction = keyof typeof accountActions

/** 본인확인 → (아이디 찾기면 이메일 보기) → 새 비밀번호 → 완료 */
type Step = 'verify' | 'found' | 'password' | 'done' | 'not-found' | 'withdrawn'

/** 아이디 찾기와 비밀번호 재설정. 가입할 때와 같은 휴대폰 본인확인으로 계정을 찾는다. */
export function Component({ action }: { action: AccountAction }) {
  const [step, setStep] = useState<Step>('verify')
  const [account, setAccount] = useState<FoundAccount | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [passwordMismatch, setPasswordMismatch] = useState(false)

  /** 본인확인 결과로 계정을 찾는다(창으로 끝났거나, 모바일에서 돌아왔을 때) */
  async function applyVerification(verification: Promise<VerificationOutcome>) {
    setBusy(true)
    setMessage('')
    try {
      const outcome = await verification
      if (!outcome.verified) throw new Error('본인확인 정보가 부족해요. 다른 인증 수단으로 다시 본인확인해 주세요.')
      const found = await findAccount()
      setAccount(found)
      setStep(!found ? 'not-found' : action === 'find-account' ? 'found' : 'password')
    } catch (error) {
      if (error instanceof WithdrawnAccount) setStep('withdrawn')
      else setMessage(error instanceof Error ? error.message : '본인확인을 완료하지 못했어요.')
    } finally {
      setBusy(false)
    }
  }

  // 모바일 본인확인은 이 화면으로 돌아오며 주소에 결과를 붙여 준다. 한 번만 처리하고 주소에서 지운다.
  useEffect(() => {
    const location = new URL(window.location.href)
    const id = location.searchParams.get('identityVerificationId')
    const failed = location.searchParams.has('code')
    if (!id && !failed) return
    for (const key of ['identityVerificationId', 'code', 'message', 'pgCode', 'pgMessage', 'txId']) {
      location.searchParams.delete(key)
    }
    window.history.replaceState(null, '', location)
    if (failed || !id) {
      queueMicrotask(() => setMessage('본인확인을 완료하지 못했어요. 다시 시도해 주세요.'))
      return
    }
    queueMicrotask(() => void applyVerification(completeVerification(id)))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  async function handleReset(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    const form = new FormData(event.currentTarget)
    const password = String(form.get('password') ?? '')
    if (password !== form.get('passwordConfirmation')) {
      setPasswordMismatch(true)
      return
    }
    if (password.length < 8 || password.length > 128 || !password.trim()) {
      setMessage('비밀번호는 8자 이상 128자 이하로 입력해 주세요.')
      return
    }
    setBusy(true)
    setMessage('')
    try {
      await resetPassword(password)
      setStep('done')
    } catch (error) {
      if (error instanceof VerificationExpired) setStep('verify')
      setMessage(error instanceof Error ? error.message : '비밀번호를 바꾸지 못했어요.')
    } finally {
      setBusy(false)
    }
  }

  const email = account?.email ?? ''
  const socialNames = account?.socialProviders.map(socialName).join(', ')
  const title = step === 'password' || step === 'done' ? accountActions['reset-password'] : accountActions[action]

  return (
    <AccountLayout title={title}>
      {step === 'verify' && (
        <div className={styles.form}>
          <p className={styles.verificationHint}>
            {action === 'find-account'
              ? '가입한 분 명의의 휴대폰으로 본인확인하면 가입한 이메일을 알려 드려요.'
              : '가입한 분 명의의 휴대폰으로 본인확인하면 비밀번호를 새로 정할 수 있어요.'}
          </p>
          <button className={styles.submit} type="button" disabled={busy}
            onClick={() => void applyVerification(startIdentityVerification(window.location.href))}>
            {busy ? '본인확인 진행 중' : '휴대폰으로 본인확인'}
          </button>
        </div>
      )}

      {step === 'found' && (
        <div className={styles.form}>
          <div className={styles.field}>
            <label htmlFor="found-email">가입한 이메일</label>
            <input id="found-email" value={email} readOnly />
          </div>
          {socialNames && (
            <p className={styles.verificationHint}>
              {account?.hasPassword
                ? `${socialNames} 로그인도 연결되어 있어요.`
                : `비밀번호 없이 ${socialNames} 로그인으로 가입한 계정이에요. 로그인 화면에서 ${socialNames} 로그인을 눌러 주세요.`}
            </p>
          )}
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/">로그인하기</Link>
          <button className={styles.secondarySubmit} type="button" onClick={() => setStep('password')}>
            {account?.hasPassword ? '비밀번호 재설정' : '비밀번호 만들기'}
          </button>
        </div>
      )}

      {step === 'password' && (
        <form className={styles.form} onSubmit={handleReset} onChange={(event) => {
          setMessage('')
          const form = new FormData(event.currentTarget)
          const confirmation = form.get('passwordConfirmation')
          setPasswordMismatch(Boolean(confirmation) && form.get('password') !== confirmation)
        }}>
          <div className={styles.field}>
            <label htmlFor="reset-email">이메일</label>
            <input id="reset-email" type="email" autoComplete="username" value={email} readOnly />
          </div>
          <PasswordField id="reset-password" name="password" label="새 비밀번호" autoComplete="new-password"
            placeholder="8자 이상" />
          <PasswordField id="reset-password-confirmation" name="passwordConfirmation" label="새 비밀번호 확인"
            autoComplete="new-password" error={passwordMismatch ? '비밀번호가 일치하지 않아요.' : undefined} />
          <button className={styles.submit} type="submit" disabled={busy}>
            {busy ? '바꾸는 중' : '비밀번호 바꾸기'}
          </button>
        </form>
      )}

      {step === 'done' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">
            새 비밀번호를 저장했어요. 다른 기기에서도 로그아웃되니 새 비밀번호로 다시 로그인해 주세요.
          </p>
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/">로그인하기</Link>
        </div>
      )}

      {step === 'not-found' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">본인확인한 분이 가입한 계정이 없어요.</p>
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/signup">회원가입</Link>
        </div>
      )}

      {step === 'withdrawn' && <WithdrawnNotice />}

      <p className={styles.message} role="status">{message}</p>
      {step !== 'found' && step !== 'done' && (
        <nav className={styles.accountLinks} aria-label="계정 메뉴">
          <Link to="/">로그인으로 돌아가기</Link>
          {step === 'verify' && (action === 'reset-password'
            ? <Link to="/find-account">아이디 찾기</Link>
            : <Link to="/reset-password">비밀번호 재설정</Link>)}
        </nav>
      )}
    </AccountLayout>
  )
}
