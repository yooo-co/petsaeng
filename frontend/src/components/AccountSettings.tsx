import { useEffect, useState, type SubmitEvent } from 'react'
import { createPortal } from 'react-dom'
import { Link, useNavigate } from 'react-router'
import { type Account, changePassword, changePhone, formatPhone, getAccount } from '../api/account'
import { completeVerification, startIdentityVerification, type VerificationOutcome } from '../api/identityVerification'
import { socialName } from '../pages/login/socialProviders'
import Modal from './Modal'
import formStyles from './ReservationForm.module.scss'
import styles from './AccountSettings.module.scss'

/**
 * 로그인 계정: 비밀번호 바꾸기(지금 비밀번호를 다시 확인한다. 소셜로 가입해 없으면 본인확인으로 만든다), 휴대폰 번호 바꾸기(다시 본인확인한다).
 * 가입 이메일은 로그인 아이디라, 이름은 본인확인한 정보라 보여 주기만 한다.
 */
export default function AccountSettings() {
  const navigate = useNavigate()
  const [account, setAccount] = useState<Account | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')
  const [phoneBusy, setPhoneBusy] = useState(false)
  const [phoneError, setPhoneError] = useState('')

  /** 본인확인 결과로 번호를 바꾼다(팝업으로 끝났거나, 모바일에서 돌아왔을 때) */
  async function applyVerification(outcome: Promise<VerificationOutcome>) {
    setPhoneBusy(true)
    setPhoneError('')
    setNotice('')
    try {
      const result = await outcome
      if (!result.verified) throw new Error(result.warning ?? '본인확인을 마치지 못했어요.')
      setAccount(await changePhone())
      setNotice('휴대폰 번호를 바꿨어요. 예약한 업체에도 새 번호로 보여요.')
    } catch (failure) {
      setPhoneError(failure instanceof Error ? failure.message : '휴대폰 번호를 바꾸지 못했어요.')
    } finally {
      setPhoneBusy(false)
    }
  }

  // 모바일 본인확인은 이 화면으로 돌아오며 주소에 결과를 붙여 준다. 한 번만 처리하고 주소에서 지운다.
  useEffect(() => {
    const params = new URLSearchParams(window.location.search)
    const id = params.get('identityVerificationId')
    if (!id) return
    const failed = params.has('code')
    for (const key of ['identityVerificationId', 'code', 'message', 'pgCode', 'pgMessage', 'txId']) params.delete(key)
    const query = params.toString()
    window.history.replaceState(null, '', `${window.location.pathname}${query ? `?${query}` : ''}`)
    if (failed) {
      queueMicrotask(() => setPhoneError('본인확인을 마치지 못했어요. 다시 시도해 주세요.'))
      return
    }
    queueMicrotask(() => void applyVerification(completeVerification(id)))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    getAccount(controller.signal).then(setAccount).catch(() => {
      if (!controller.signal.aborted) setLoadError(true)
    })
    return () => controller.abort()
  }, [])

  if (loadError) return <p role="alert" className={styles.error}>계정 정보를 불러오지 못했어요.</p>
  if (!account) return <p role="status" className={styles.muted}>불러오는 중이에요.</p>

  return (
    <>
      {notice && <p className={styles.notice} role="status">{notice}</p>}
      <dl className={styles.rows}>
        <div>
          <dt>가입 이메일</dt>
          <dd>{account.email} <small>로그인 아이디</small></dd>
        </div>
        <div>
          <dt>비밀번호</dt>
          {account.hasPassword ? (
            <>
              <dd>••••••••</dd>
              <button type="button" onClick={() => setEditing(true)}>비밀번호 바꾸기</button>
            </>
          ) : (
            <>
              <dd>없음 <small>간편 로그인으로 가입</small></dd>
              <button type="button" onClick={() => navigate('/reset-password')}>비밀번호 만들기</button>
            </>
          )}
        </div>
        {account.socialProviders.length > 0 && (
          <div>
            <dt>간편 로그인</dt>
            <dd>{account.socialProviders.map(socialName).join(', ')} <small>연결됨</small></dd>
          </div>
        )}
        <div>
          <dt>이름</dt>
          <dd>{account.name}</dd>
        </div>
        <div>
          <dt>휴대폰</dt>
          <dd>{formatPhone(account.phoneNumber)} <small>본인확인한 번호</small></dd>
          <button type="button" disabled={phoneBusy}
            onClick={() => void applyVerification(startIdentityVerification(window.location.href))}>
            {phoneBusy ? '확인 중' : '번호 바꾸기'}
          </button>
        </div>
      </dl>
      {phoneError && <p role="alert" className={styles.error}>{phoneError}</p>}
      <p className={styles.accountLinks}>
        <Link to="/privacy" target="_blank">개인정보처리방침</Link>
        <Link to="/withdraw">회원 탈퇴</Link>
      </p>

      {/* 둘러싼 화면의 버튼·입력 칸 모양이 폼에 섞이지 않게 body에 띄운다. */}
      {createPortal(<Modal open={editing} title="비밀번호 바꾸기" dismissible={!busy} onClose={() => setEditing(false)}>
        <PasswordForm onBusy={setBusy} onClose={() => setEditing(false)} onChanged={() => {
          setEditing(false)
          setNotice('비밀번호를 바꿨어요. 다음 로그인부터 새 비밀번호를 써 주세요.')
        }} />
      </Modal>, document.body)}
    </>
  )
}

function PasswordForm({ onBusy, onClose, onChanged }: {
  onBusy: (busy: boolean) => void
  onClose: () => void
  onChanged: () => void
}) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const next = String(form.get('newPassword') ?? '')
    if (next !== form.get('newPasswordConfirmation')) {
      setError('새 비밀번호가 서로 달라요.')
      return
    }
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      await changePassword(String(form.get('currentPassword') ?? ''), next)
      onChanged()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '비밀번호를 바꾸지 못했어요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <label className={formStyles.field}>지금 비밀번호
        <input name="currentPassword" type="password" required autoComplete="current-password" />
      </label>
      <label className={formStyles.field}><span>새 비밀번호 <small>(8자 이상)</small></span>
        <input name="newPassword" type="password" required minLength={8} maxLength={128} autoComplete="new-password" />
      </label>
      <label className={formStyles.field}>새 비밀번호 확인
        <input name="newPasswordConfirmation" type="password" required minLength={8} maxLength={128}
          autoComplete="new-password" />
      </label>
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" className="cancel-button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '바꾸는 중' : '비밀번호 바꾸기'}</button>
      </div>
    </form>
  )
}
