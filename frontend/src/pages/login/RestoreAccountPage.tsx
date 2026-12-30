import { Link, useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import { completeVerification, startIdentityVerification, takeVerificationReturn } from '../../api/identityVerification'
import type { VerificationOutcome } from '../../api/identityVerification'
import { getMemberProfile, memberHome } from '../../api/session'
import { restoreAccount, type RestoreResult } from '../../api/withdrawal'
import AccountLayout from './AccountLayout'
import styles from './LoginPage.module.scss'

/** 탈퇴한 계정 복구(/restore-account). 가입할 때와 같은 휴대폰 본인확인으로 되살리고 바로 로그인한다. */
export function Component() {
  const navigate = useNavigate()
  const [result, setResult] = useState<RestoreResult | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')

  /** 본인확인 결과로 복구한다(창으로 끝났거나, 모바일에서 돌아왔을 때) */
  async function restore(verification: Promise<VerificationOutcome>) {
    setBusy(true)
    setMessage('')
    try {
      const outcome = await verification
      if (!outcome.verified) throw new Error('본인확인 정보가 부족해요. 다른 인증 수단으로 다시 본인확인해 주세요.')
      setResult(await restoreAccount())
    } catch (error) {
      setMessage(error instanceof Error ? error.message : '계정을 복구하지 못했어요.')
    } finally {
      setBusy(false)
    }
  }

  useEffect(() => {
    const returned = takeVerificationReturn()
    if (!returned) return
    const { id } = returned
    queueMicrotask(() => {
      if (id) void restore(completeVerification(id))
      else setMessage('본인확인을 완료하지 못했어요. 다시 시도해 주세요.')
    })
  }, [])

  async function goHome() {
    const profile = await getMemberProfile().catch(() => null)
    navigate(profile ? memberHome(profile) : '/', { replace: true })
  }

  return (
    <AccountLayout title={result === 'restored' ? '계정을 복구했어요' : '계정 복구'}>
      {!result && (
        <div className={styles.form}>
          <p className={styles.verificationHint}>
            탈퇴하고 30일이 지나지 않았다면 계정과 반려동물 기록을 되살릴 수 있어요. 가입한 분 명의의 휴대폰으로 본인확인해 주세요.
          </p>
          <button className={styles.submit} type="button" disabled={busy}
            onClick={() => void restore(startIdentityVerification(window.location.href))}>
            {busy ? '확인 중' : '본인확인하고 복구하기'}
          </button>
        </div>
      )}

      {result === 'restored' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">
            쓰던 기록이 그대로 있어요. 취소된 예약은 돌아오지 않고, 함께 돌보던 가족은 다시 초대해 주세요.
          </p>
          <button className={styles.submit} type="button" onClick={() => void goHome()}>시작하기</button>
        </div>
      )}

      {result === 'active' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">탈퇴하지 않은 계정이에요. 바로 로그인하면 돼요.</p>
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/">로그인하기</Link>
        </div>
      )}

      {result === 'none' && (
        <div className={styles.form}>
          <p className={styles.verificationHint} role="status">
            복구할 계정이 없어요. 탈퇴하고 30일이 지났다면 새로 가입해 주세요.
          </p>
          <Link className={`${styles.submit} ${styles.submitLink}`} to="/signup">회원가입</Link>
        </div>
      )}

      <p className={styles.message} role="status">{message}</p>
      {!result && (
        <nav className={styles.accountLinks} aria-label="계정 메뉴"><Link to="/">로그인으로 돌아가기</Link></nav>
      )}
    </AccountLayout>
  )
}
