import { useEffect, useState, type FormEvent } from 'react'
import { KeyRound, Pencil, RefreshCw, UserPlus } from 'lucide-react'
import {
  type OperatorAccount, type OperatorPermission, createOperatorAccount, getOperatorAccounts, operatorPermissions,
  resetOperatorPassword, temporaryPassword, updateOperatorAccount,
} from '../../api/operatorAuth'
import OperatorLayout from './OperatorLayout'
import styles from './OperatorPage.module.scss'
import accountStyles from './OperatorAccounts.module.scss'

function formatDateTime(value: string | null) {
  if (!value) return '아직 없음'
  return new Intl.DateTimeFormat('ko-KR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Seoul' })
    .format(new Date(value))
}

function PermissionChecks({ value, onChange, disabled }: {
  value: OperatorPermission[]
  onChange: (next: OperatorPermission[]) => void
  disabled?: boolean
}) {
  return (
    <fieldset className={accountStyles.permissions} disabled={disabled}>
      <legend>권한</legend>
      {operatorPermissions.map((permission) => (
        <label key={permission.code}>
          <input type="checkbox" checked={value.includes(permission.code)} onChange={(event) => onChange(
            event.target.checked ? [...value, permission.code] : value.filter((code) => code !== permission.code))} />
          {permission.label}
        </label>
      ))}
    </fieldset>
  )
}

/** 임시 비밀번호는 만든 직후 한 번만 보여 준다. 서버에는 해시만 남는다. */
type Issued = { loginId: string; password: string }

function NewAccountForm({ onCreated }: { onCreated: (account: OperatorAccount, issued: Issued) => void }) {
  const [loginId, setLoginId] = useState('')
  const [name, setName] = useState('')
  const [permissions, setPermissions] = useState<OperatorPermission[]>([])
  const [password, setPassword] = useState(() => temporaryPassword())
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent) {
    event.preventDefault()
    setSaving(true)
    setError('')
    try {
      const created = await createOperatorAccount({ loginId: loginId.trim(), name: name.trim(), permissions,
        temporaryPassword: password })
      onCreated(created, { loginId: created.loginId, password })
      setLoginId('')
      setName('')
      setPermissions([])
      setPassword(temporaryPassword())
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '운영자를 만들지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className={accountStyles.newForm} onSubmit={submit}>
      <h2><UserPlus size={18} aria-hidden="true" /> 운영자 추가</h2>
      <div className={accountStyles.row}>
        <label>아이디
          <input value={loginId} onChange={(event) => setLoginId(event.target.value)} required maxLength={30}
            pattern="[A-Za-z0-9][A-Za-z0-9._\-]{2,29}" autoCapitalize="none" spellCheck={false}
            aria-describedby="login-id-rule" />
          <small id="login-id-rule">영문·숫자·. _ - 3~30자</small>
        </label>
        <label>이름
          <input value={name} onChange={(event) => setName(event.target.value)} required maxLength={40} />
        </label>
      </div>
      <PermissionChecks value={permissions} onChange={setPermissions} />
      <label>임시 비밀번호
        <span className={accountStyles.passwordRow}>
          <input value={password} onChange={(event) => setPassword(event.target.value)} required minLength={10}
            maxLength={128} spellCheck={false} autoComplete="off" />
          <button type="button" onClick={() => setPassword(temporaryPassword())}>
            <RefreshCw size={14} aria-hidden="true" /> 새로 만들기
          </button>
        </span>
        <small>운영자에게 전달하면, 처음 로그인할 때 자기 비밀번호로 바꾸게 돼요.</small>
      </label>
      {error && <p className={accountStyles.error} role="alert">{error}</p>}
      <button type="submit" className={accountStyles.primary} disabled={saving}>{saving ? '만드는 중' : '운영자 만들기'}</button>
    </form>
  )
}

function AccountRow({ account, onChanged, onIssued }: {
  account: OperatorAccount
  onChanged: (account: OperatorAccount, message: string) => void
  onIssued: (issued: Issued) => void
}) {
  const [editing, setEditing] = useState(false)
  const [name, setName] = useState(account.name)
  const [permissions, setPermissions] = useState(account.permissions)
  const [active, setActive] = useState(account.active)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function save(event: FormEvent) {
    event.preventDefault()
    setSaving(true)
    setError('')
    try {
      const updated = await updateOperatorAccount(account.id, { name: name.trim(), permissions, active })
      onChanged(updated, `${updated.name} 계정을 저장했어요. 로그인해 있어도 바로 반영돼요.`)
      setEditing(false)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  async function reset() {
    const password = temporaryPassword()
    setSaving(true)
    setError('')
    try {
      const updated = await resetOperatorPassword(account.id, password)
      onChanged(updated, '')
      onIssued({ loginId: updated.loginId, password })
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '임시 비밀번호를 정하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  const labels = operatorPermissions.filter((item) => account.permissions.includes(item.code)).map((item) => item.label)

  return (
    <li className={accountStyles.account} data-inactive={!account.active || undefined}>
      <div className={accountStyles.summary}>
        <div>
          <strong>{account.name}</strong> <span className={accountStyles.loginId}>{account.loginId}</span>
          <p>
            {account.superAdmin ? '모든 메뉴 + 운영자 계정 관리' : labels.length ? labels.join(' · ') : '권한 없음'}
          </p>
          <small>마지막 로그인 {formatDateTime(account.lastLoginAt)}</small>
        </div>
        <div className={accountStyles.badges}>
          {account.superAdmin && <span className={styles.badge} data-status="approved">최고 관리자</span>}
          {!account.active && <span className={styles.badge} data-status="canceled">꺼짐</span>}
          {account.mustChangePassword && <span className={styles.badge}>비밀번호 변경 대기</span>}
        </div>
        {!account.superAdmin && !editing && (
          <div className={accountStyles.rowActions}>
            <button type="button" onClick={() => setEditing(true)}><Pencil size={14} aria-hidden="true" /> 수정</button>
            <button type="button" onClick={() => void reset()} disabled={saving}>
              <KeyRound size={14} aria-hidden="true" /> 임시 비밀번호 발급
            </button>
          </div>
        )}
      </div>
      {editing && (
        <form className={accountStyles.editForm} onSubmit={save}>
          <label>이름
            <input value={name} onChange={(event) => setName(event.target.value)} required maxLength={40} />
          </label>
          <PermissionChecks value={permissions} onChange={setPermissions} />
          <label className={accountStyles.inline}>
            <input type="checkbox" checked={active} onChange={(event) => setActive(event.target.checked)} />
            계정 사용 (끄면 바로 로그아웃되고 다시 로그인할 수 없어요)
          </label>
          <div className={accountStyles.rowActions}>
            <button type="button" onClick={() => {
              setEditing(false)
              setName(account.name)
              setPermissions(account.permissions)
              setActive(account.active)
            }} disabled={saving}>취소</button>
            <button type="submit" className={accountStyles.primary} disabled={saving}>{saving ? '저장 중' : '저장'}</button>
          </div>
        </form>
      )}
      {error && <p className={accountStyles.error} role="alert">{error}</p>}
    </li>
  )
}

function Accounts() {
  const [accounts, setAccounts] = useState<OperatorAccount[] | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [notice, setNotice] = useState('')
  const [issued, setIssued] = useState<Issued | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    getOperatorAccounts(controller.signal).then(setAccounts).catch(() => {
      if (!controller.signal.aborted) setLoadError(true)
    })
    return () => controller.abort()
  }, [])

  function replace(account: OperatorAccount) {
    setAccounts((previous) => previous && previous.map((item) => item.id === account.id ? account : item))
  }

  return (
    <div className={accountStyles.layout}>
      <section className={styles.panel} aria-labelledby="accounts-title">
        <h2 id="accounts-title">운영자 목록</h2>
        {notice && <p className={styles.notice} role="status">{notice}</p>}
        {issued && (
          <div className={accountStyles.issued} role="status">
            <strong>{issued.loginId}</strong> 임시 비밀번호: <code>{issued.password}</code>
            <p>운영자에게 안전한 방법으로 전달해 주세요. 이 화면을 벗어나면 다시 볼 수 없어요.</p>
            <button type="button" onClick={() => void navigator.clipboard?.writeText(issued.password)}>복사</button>
          </div>
        )}
        {loadError && <p role="alert" className={styles.empty}>운영자 목록을 불러오지 못했어요.</p>}
        {!accounts && !loadError && <p role="status" className={styles.empty}>불러오는 중이에요.</p>}
        {accounts && (
          <ul className={accountStyles.accounts}>
            {accounts.map((account) => (
              <AccountRow key={account.id} account={account}
                onChanged={(updated, message) => {
                  replace(updated)
                  if (message) {
                    setNotice(message)
                    setIssued(null)
                  }
                }}
                onIssued={(next) => {
                  setIssued(next)
                  setNotice('')
                }} />
            ))}
          </ul>
        )}
      </section>
      <section className={styles.panel} aria-label="운영자 추가">
        <NewAccountForm onCreated={(account, next) => {
          setAccounts((previous) => previous ? [...previous, account] : [account])
          setIssued(next)
          setNotice('')
        }} />
      </section>
    </div>
  )
}

export function Component() {
  return (
    <OperatorLayout title="운영자 계정" requires="super_admin">
      <Accounts />
    </OperatorLayout>
  )
}

export default Component
