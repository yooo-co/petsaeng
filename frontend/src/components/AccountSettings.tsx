import { useEffect, useState, type FormEvent } from 'react'
import { type Account, changeEmail, changePassword, formatPhone, getAccount } from '../api/account'
import Modal from './Modal'
import formStyles from './ReservationForm.module.scss'
import styles from './AccountSettings.module.scss'

/**
 * 로그인 계정: 가입 이메일·비밀번호 바꾸기. 둘 다 지금 비밀번호를 다시 확인한다.
 * 이름·휴대폰은 본인확인한 정보라 보여 주기만 한다.
 */
export default function AccountSettings() {
  const [account, setAccount] = useState<Account | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [editing, setEditing] = useState<'email' | 'password' | null>(null)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState('')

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
          <dd>{account.email}</dd>
          <button type="button" onClick={() => setEditing('email')}>이메일 바꾸기</button>
        </div>
        <div>
          <dt>비밀번호</dt>
          <dd>••••••••</dd>
          <button type="button" onClick={() => setEditing('password')}>비밀번호 바꾸기</button>
        </div>
        <div>
          <dt>이름</dt>
          <dd>{account.name}</dd>
        </div>
        <div>
          <dt>휴대폰</dt>
          <dd>{formatPhone(account.phoneNumber)} <small>본인확인한 번호</small></dd>
        </div>
      </dl>

      <Modal open={editing === 'email'} title="이메일 바꾸기" dismissible={!busy} onClose={() => setEditing(null)}>
        <EmailForm current={account.email} onBusy={setBusy} onClose={() => setEditing(null)} onChanged={(changed) => {
          setAccount(changed)
          setEditing(null)
          setNotice('가입 이메일을 바꿨어요. 다음 로그인부터 새 이메일로 로그인해 주세요.')
        }} />
      </Modal>
      <Modal open={editing === 'password'} title="비밀번호 바꾸기" dismissible={!busy} onClose={() => setEditing(null)}>
        <PasswordForm onBusy={setBusy} onClose={() => setEditing(null)} onChanged={() => {
          setEditing(null)
          setNotice('비밀번호를 바꿨어요. 다음 로그인부터 새 비밀번호를 써 주세요.')
        }} />
      </Modal>
    </>
  )
}

function EmailForm({ current, onBusy, onClose, onChanged }: {
  current: string
  onBusy: (busy: boolean) => void
  onClose: () => void
  onChanged: (account: Account) => void
}) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setSaving(true)
    onBusy(true)
    setError('')
    try {
      onChanged(await changeEmail(String(form.get('currentPassword') ?? ''), String(form.get('newEmail') ?? '')))
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '이메일을 바꾸지 못했어요.')
    } finally {
      setSaving(false)
      onBusy(false)
    }
  }

  return (
    <form className={formStyles.form} onSubmit={(event) => void submit(event)}>
      <p className={formStyles.hint}>지금 이메일: {current}</p>
      <label className={formStyles.field}>새 이메일
        <input name="newEmail" type="email" required maxLength={254} autoComplete="email" />
      </label>
      <label className={formStyles.field}>지금 비밀번호
        <input name="currentPassword" type="password" required autoComplete="current-password" />
      </label>
      {error && <p className={formStyles.error} role="alert">{error}</p>}
      <div className={formStyles.actions}>
        <button type="button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '바꾸는 중' : '이메일 바꾸기'}</button>
      </div>
    </form>
  )
}

function PasswordForm({ onBusy, onClose, onChanged }: {
  onBusy: (busy: boolean) => void
  onClose: () => void
  onChanged: () => void
}) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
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
        <button type="button" onClick={onClose} disabled={saving}>취소</button>
        <button type="submit" disabled={saving}>{saving ? '바꾸는 중' : '비밀번호 바꾸기'}</button>
      </div>
    </form>
  )
}
