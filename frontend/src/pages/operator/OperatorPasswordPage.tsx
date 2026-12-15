import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { changeOperatorPassword } from '../../api/operatorAuth'
import OperatorLayout from './OperatorLayout'
import { useOperator } from './operatorContext'
import { operatorHome } from './operatorHome'
import styles from './OperatorAuth.module.scss'

function PasswordForm() {
  const me = useOperator()
  const navigate = useNavigate()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [done, setDone] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (next !== confirm) {
      setError('새 비밀번호 두 칸이 서로 달라요.')
      return
    }
    setSaving(true)
    setError('')
    try {
      const updated = await changeOperatorPassword(current, next)
      if (me?.mustChangePassword) {
        navigate(operatorHome(updated), { replace: true })
        return
      }
      setDone(true)
      setCurrent('')
      setNext('')
      setConfirm('')
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '비밀번호를 바꾸지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className={styles.panelForm} onSubmit={submit}>
      {me?.mustChangePassword && (
        <p className={styles.notice} role="status">
          임시 비밀번호로 로그인했어요. 자기만 아는 비밀번호로 바꾸면 메뉴를 쓸 수 있어요.
        </p>
      )}
      {done && <p className={styles.notice} role="status">비밀번호를 바꿨어요.</p>}
      <label>지금 비밀번호
        <input type="password" value={current} onChange={(event) => setCurrent(event.target.value)} required
          autoComplete="current-password" />
      </label>
      <label>새 비밀번호
        <input type="password" value={next} onChange={(event) => setNext(event.target.value)} required
          minLength={10} maxLength={128} autoComplete="new-password" aria-describedby="password-rule" />
        <small id="password-rule">10자 이상, 아이디는 넣을 수 없어요.</small>
      </label>
      <label>새 비밀번호 확인
        <input type="password" value={confirm} onChange={(event) => setConfirm(event.target.value)} required
          minLength={10} maxLength={128} autoComplete="new-password" />
      </label>
      {error && <p className={styles.error} role="alert">{error}</p>}
      <button type="submit" disabled={saving}>{saving ? '바꾸는 중' : '비밀번호 바꾸기'}</button>
    </form>
  )
}

export function Component() {
  return (
    <OperatorLayout title="비밀번호 변경" passwordPage>
      <PasswordForm />
    </OperatorLayout>
  )
}

export default Component
