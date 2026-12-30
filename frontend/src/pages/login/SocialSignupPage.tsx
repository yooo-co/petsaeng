import { Link, useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import type { SubmitEvent } from 'react'
import { WithdrawnAccount } from '../../api/http'
import { completeVerification, startIdentityVerification } from '../../api/identityVerification'
import type { VerificationOutcome } from '../../api/identityVerification'
import { takeLinkPath } from '../../api/petNotebook'
import { getMemberProfile, memberHome } from '../../api/session'
import { finishSocialSignup, getPendingSignup, SocialLoginExpired } from '../../api/socialLogin'
import type { PendingSignup } from '../../api/socialLogin'
import AccountLayout from './AccountLayout'
import { socialName } from './socialProviders'
import WithdrawnNotice from './WithdrawnNotice'
import styles from './LoginPage.module.scss'

/** 본인확인 → (이메일을 못 받았거나 이미 쓰는 이메일이면 입력) → 완료. 기존 회원이면 연결했다고 알려 준다. */
type Step = 'loading' | 'verify' | 'email' | 'linked' | 'expired' | 'withdrawn'

/** 소셜 계정으로 처음 로그인한 사람의 가입 마무리. 실명은 소셜 업체가 아니라 본인확인에서 받는다. */
export function Component() {
  const navigate = useNavigate()
  const [step, setStep] = useState<Step>('loading')
  const [pending, setPending] = useState<PendingSignup | null>(null)
  const [linkedEmail, setLinkedEmail] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const name = pending ? socialName(pending.provider) : '간편 로그인'

  async function finish(email?: string) {
    const result = await finishSocialSignup(email)
    if (!result) {
      setStep('verify')
      setMessage('본인확인 시간이 만료됐어요. 다시 본인확인해 주세요.')
    } else if (result.status === 'created') {
      navigate(takeLinkPath() ?? '/home', { replace: true })
    } else if (result.status === 'linked') {
      setLinkedEmail(result.email)
      setStep('linked')
    } else {
      setStep('email')
      setMessage(result.status === 'email_taken'
        ? `${result.email} 주소는 다른 회원이 쓰고 있어요. 다른 이메일을 입력해 주세요.` : '')
    }
  }

  async function run(work: () => Promise<void>) {
    if (busy) return
    setBusy(true)
    setMessage('')
    try {
      await work()
    } catch (error) {
      if (error instanceof SocialLoginExpired) setStep('expired')
      else if (error instanceof WithdrawnAccount) setStep('withdrawn')
      else setMessage(error instanceof TypeError || !(error instanceof Error)
        ? '가입 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.' : error.message)
    } finally {
      setBusy(false)
    }
  }

  /** 본인확인이 끝나면(창으로 끝났거나, 모바일에서 돌아왔을 때) 바로 가입까지 마친다. */
  function applyVerification(verification: () => Promise<VerificationOutcome>) {
    return run(async () => {
      const outcome = await verification()
      if (!outcome.verified) throw new Error(outcome.warning ?? '본인확인을 완료하지 못했어요.')
      await finish()
    })
  }

  useEffect(() => {
    const controller = new AbortController()
    getPendingSignup(controller.signal).then((found) => {
      setPending(found)
      // 본인확인에서 돌아와 먼저 끝난 단계가 있으면 그대로 둔다.
      setStep((current) => current === 'loading' ? (found ? 'verify' : 'expired') : current)
    }).catch(() => {
      if (controller.signal.aborted) return
      setStep((current) => current === 'loading' ? 'expired' : current)
    })
    return () => controller.abort()
  }, [])

  // 모바일 본인확인은 이 화면으로 돌아오며 주소에 결과를 붙여 준다. 한 번만 처리하고 주소에서 지운다.
  useEffect(() => {
    const location = new URL(window.location.href)
    const id = location.searchParams.get('identityVerificationId')
    const failed = location.searchParams.has('code')
    if (!id && !failed) return
    for (const key of ['identityVerificationId', 'code', 'message', 'pgCode', 'pgMessage', 'txId']) {
      location.searchParams.delete(key)
    }
    window.history.replaceState(window.history.state, '', location)
    if (failed || !id) {
      queueMicrotask(() => setMessage('본인확인을 완료하지 못했어요. 다시 시도해 주세요.'))
      return
    }
    queueMicrotask(() => void applyVerification(() => completeVerification(id)))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  function submitEmail(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const email = String(new FormData(event.currentTarget).get('email') ?? '').trim()
    void run(() => finish(email))
  }

  function goHome() {
    void run(async () => {
      const linkPath = takeLinkPath()
      if (linkPath) {
        navigate(linkPath, { replace: true })
        return
      }
      const profile = await getMemberProfile()
      navigate(profile ? memberHome(profile) : '/', { replace: true })
    })
  }

  return (
    <AccountLayout title={step === 'linked' ? `${name} 연결 완료` : step === 'expired' || step === 'withdrawn' ? '간편 로그인' : `${name}로 가입하기`}>
      {step === 'loading' && <p className={styles.verificationHint} role="status">불러오는 중이에요.</p>}

      {step === 'verify' && (
        <div className={styles.form}>
          {pending?.email && (
            <div className={styles.field}>
              <label htmlFor="social-email">{name}에서 받은 이메일</label>
              <input id="social-email" value={pending.email} readOnly />
            </div>
          )}
          <p className={styles.verificationHint}>
            처음 한 번만 휴대폰으로 본인확인하면 가입이 끝나요. 이미 펫생 회원이면 쓰던 계정에 {name} 로그인을 연결해 드려요.
          </p>
          <button className={styles.submit} type="button" disabled={busy}
            onClick={() => void applyVerification(() => startIdentityVerification(window.location.href))}>
            {busy ? '본인확인 진행 중' : '휴대폰으로 본인확인'}
          </button>
        </div>
      )}

      {step === 'email' && (
        <form className={styles.form} onSubmit={submitEmail} onChange={() => setMessage('')}>
          <p className={styles.verificationHint}>본인확인이 끝났어요. 펫생에서 쓸 이메일을 입력해 주세요.</p>
          <div className={styles.field}>
            <label htmlFor="social-new-email">이메일</label>
            <input id="social-new-email" name="email" type="email" autoComplete="email" maxLength={254}
              placeholder="name@example.com" required />
          </div>
          <button className={styles.submit} type="submit" disabled={busy}>{busy ? '가입 중' : '가입하기'}</button>
        </form>
      )}

      {step === 'linked' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">
            이미 펫생 회원이라 쓰던 계정에 {name} 로그인을 연결했어요. 다음부터 {name}로도 바로 로그인할 수 있어요.
          </p>
          <div className={styles.field}>
            <label htmlFor="linked-email">가입한 이메일</label>
            <input id="linked-email" value={linkedEmail} readOnly />
          </div>
          <button className={styles.submit} type="button" disabled={busy} onClick={goHome}>시작하기</button>
        </div>
      )}

      {step === 'withdrawn' && <WithdrawnNotice />}

      {step === 'expired' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">
            간편 로그인 시간이 지났어요. 로그인 화면에서 다시 시작해 주세요.
          </p>
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/" replace>로그인하기</Link>
        </div>
      )}

      <p className={styles.message} role="status">{message}</p>
      {(step === 'verify' || step === 'email') && (
        <nav className={styles.accountLinks} aria-label="계정 메뉴">
          <Link to="/">로그인으로 돌아가기</Link>
        </nav>
      )}
    </AccountLayout>
  )
}
