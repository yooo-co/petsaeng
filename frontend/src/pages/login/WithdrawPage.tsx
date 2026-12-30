import { Link, useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import type { SubmitEvent } from 'react'
import { VerificationExpired } from '../../api/accountRecovery'
import { completeVerification, startIdentityVerification, takeVerificationReturn } from '../../api/identityVerification'
import type { VerificationOutcome } from '../../api/identityVerification'
import { rememberLoginId } from '../../api/rememberedLogin'
import { getWithdrawalInfo, verifyWithdrawal, withdraw } from '../../api/withdrawal'
import type { WithdrawalInfo } from '../../api/withdrawal'
import Select from '../../components/Select'
import { privacyInfo } from '../privacy/privacyInfo'
import AccountLayout from './AccountLayout'
import PasswordField from './PasswordField'
import styles from './LoginPage.module.scss'
import withdrawStyles from './WithdrawPage.module.scss'

/** 안내와 본인 확인 → 넘길 가족 고르기와 마지막 확인 → 완료 */
type Step = 'verify' | 'choose' | 'done'

/** 가족에게 넘기지 않음 */
const nobody = 'nobody'

/** 회원 탈퇴(/withdraw). 보호자와 업체 화면의 로그인 계정에서 들어온다. */
export function Component() {
  const navigate = useNavigate()
  const [info, setInfo] = useState<WithdrawalInfo | null>(null)
  const [step, setStep] = useState<Step>('verify')
  const [receivers, setReceivers] = useState<Record<string, string>>({})
  const [restorableUntil, setRestorableUntil] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')

  async function run(work: () => Promise<void>) {
    if (busy) return
    setBusy(true)
    setMessage('')
    try {
      await work()
    } catch (error) {
      if (error instanceof VerificationExpired) setStep('verify')
      setMessage(error instanceof TypeError || !(error instanceof Error)
        ? '서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.' : error.message)
    } finally {
      setBusy(false)
    }
  }

  function verifyByPhone(verification: () => Promise<VerificationOutcome>) {
    return run(async () => {
      const outcome = await verification()
      if (!outcome.verified) throw new Error('본인확인 정보가 부족해요. 다른 인증 수단으로 다시 본인확인해 주세요.')
      await verifyWithdrawal()
      setStep('choose')
    })
  }

  useEffect(() => {
    const controller = new AbortController()
    getWithdrawalInfo(controller.signal).then((found) => {
      if (found) setInfo(found)
      else navigate('/', { replace: true })
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) setMessage(error instanceof Error ? error.message : '탈퇴 정보를 불러오지 못했어요.')
    })
    return () => controller.abort()
  }, [navigate])

  useEffect(() => {
    const returned = takeVerificationReturn()
    if (!returned) return
    const { id } = returned
    queueMicrotask(() => {
      if (id) void verifyByPhone(() => completeVerification(id))
      else setMessage('본인확인을 완료하지 못했어요. 다시 시도해 주세요.')
    })
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  function submitPassword(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const password = String(new FormData(event.currentTarget).get('password') ?? '')
    void run(async () => {
      await verifyWithdrawal(password)
      setStep('choose')
    })
  }

  function submitWithdrawal(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    void run(async () => {
      const handovers = Object.entries(receivers).filter(([, memberId]) => memberId !== nobody)
        .map(([petId, memberId]) => ({ petId, memberId }))
      setRestorableUntil(await withdraw(handovers))
      rememberLoginId(null)
      setStep('done')
    })
  }

  const sharedPets = info?.pets.filter((pet) => pet.family.length > 0) ?? []
  const keptPets = info?.pets.filter((pet) => (receivers[pet.id] ?? nobody) === nobody) ?? []

  return (
    <AccountLayout title={step === 'done' ? '탈퇴했어요' : '회원 탈퇴'}>
      {!info && !message && <p className={styles.verificationHint} role="status">불러오는 중이에요.</p>}

      {info?.runsBusiness && (
        <div className={styles.form}>
          <p className={styles.verificationHint}>
            운영 중인 업체가 있으면 여기서 바로 탈퇴할 수 없어요. 다른 보호자의 예약을 먼저 정리해야 해서,
            아래 이메일로 알려 주시면 확인하고 탈퇴를 도와드려요.
          </p>
          <a className={`${styles.submit} ${styles.submitLink}`}
            href={`mailto:${privacyInfo.email}?subject=${encodeURIComponent('펫생 업체 회원 탈퇴 요청')}`}>이메일로 요청하기</a>
          <p className={styles.verificationHint}>{privacyInfo.email}</p>
        </div>
      )}

      {info && !info.runsBusiness && step === 'verify' && (
        <div className={styles.form}>
          <ul className={withdrawStyles.effects}>
            <li>바로 로그아웃되고 다시 로그인할 수 없어요.</li>
            {info.pets.length > 0 && (
              <li>
                {info.pets.map((pet) => pet.name).join(', ')}의 기록을 볼 수 없어요.
                {sharedPets.length > 0 && ' 가족도 볼 수 없게 되지만, 다음 화면에서 가족에게 넘길 수 있어요.'}
              </li>
            )}
            {info.upcoming > 0 && <li>다가오는 예약 {info.upcoming}건이 취소돼요.</li>}
            {info.businessApplication && <li>업체 등록 신청이 지워져요.</li>}
            <li>30일 안에는 되살릴 수 있고, 그 뒤에는 모두 지워져요.</li>
          </ul>
          {info.hasPassword ? (
            <form className={styles.form} onSubmit={submitPassword} onChange={() => setMessage('')}>
              <PasswordField id="withdraw-password" name="password" label="비밀번호" autoComplete="current-password"
                placeholder="비밀번호 입력" />
              <button className={styles.submit} type="submit" disabled={busy}>{busy ? '확인 중' : '다음'}</button>
            </form>
          ) : (
            <button className={styles.submit} type="button" disabled={busy}
              onClick={() => void verifyByPhone(() => startIdentityVerification(window.location.href))}>
              {busy ? '본인확인 진행 중' : '휴대폰으로 본인확인'}
            </button>
          )}
        </div>
      )}

      {info && !info.runsBusiness && step === 'choose' && (
        <form className={styles.form} onSubmit={submitWithdrawal}>
          {sharedPets.map((pet) => (
            <div className={styles.field} key={pet.id}>
              <span className={withdrawStyles.label} aria-hidden="true">함께 돌보는 {pet.name}</span>
              <Select label={`${pet.name}의 기록을 넘겨받을 가족`} value={receivers[pet.id] ?? nobody}
                onChange={(memberId) => setReceivers((current) => ({ ...current, [pet.id]: memberId }))}
                options={[{ value: nobody, label: '넘기지 않기' },
                  ...pet.family.map((member) => ({ value: member.id, label: `${member.name}님에게 넘기기` }))]} />
            </div>
          ))}
          {sharedPets.length > 0 && (
            <p className={styles.verificationHint}>
              넘기면 그 가족이 바로 새 보호자가 되고 기록이 모두 남아요. 계정을 복구해도 돌아오지 않아요.
            </p>
          )}

          <p className={withdrawStyles.kept}>
            <strong>{keptPets.length > 0 ? `내 정보와 ${keptPets.map((pet) => pet.name).join(', ')}의 기록은` : '내 정보는'}</strong>
            {' '}30일 뒤에 모두 지워져요. 그 전에 본인확인하면 되살릴 수 있어요.
          </p>
          <button className={`${styles.submit} ${withdrawStyles.danger}`} type="submit" disabled={busy}>
            {busy ? '탈퇴하는 중' : '탈퇴하기'}
          </button>
        </form>
      )}

      {step === 'done' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">
            {new Date(restorableUntil).toLocaleDateString('ko-KR', { year: 'numeric', month: 'long', day: 'numeric' })}까지 쓰던 방법으로 로그인하면 계정을 되살릴 수 있어요. 그 뒤에는 모두 지워져요.
          </p>
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/" replace>처음 화면으로</Link>
        </div>
      )}

      <p className={styles.message} role="status">{message}</p>
      {step !== 'done' && (
        <nav className={styles.accountLinks} aria-label="계정 메뉴">
          <Link to={info?.runsBusiness ? '/business/info' : '/settings/account'}>탈퇴하지 않고 돌아가기</Link>
        </nav>
      )}
    </AccountLayout>
  )
}
