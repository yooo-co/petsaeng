import { useEffect, useRef, useState, type SubmitEvent, type ReactNode } from 'react'
import { Check, Copy, RefreshCw } from 'lucide-react'
import {
  type OperatorAccount, type OperatorPermission, type OperatorProfile, emptyProfile, formatPhone,
  operatorPermissions, temporaryPassword,
} from '../../api/operatorAuth'
import styles from './OperatorAccounts.module.scss'

export type AccountFormValue = {
  loginId: string
  name: string
  profile: OperatorProfile
  permissions: OperatorPermission[]
  active: boolean
  temporaryPassword: string
}

/** 입력 칸 하나. 안내 문구 자리를 늘 남겨 두어 옆 칸과 높이가 어긋나지 않게 한다. */
function Field({ label, hint, required, children }: {
  label: string
  hint?: string
  required?: boolean
  children: ReactNode
}) {
  return (
    <label className={styles.field}>
      <span className={styles.fieldLabel}>{label}{required && <em aria-hidden="true"> *</em>}</span>
      {children}
      <small>{hint ?? ' '}</small>
    </label>
  )
}

/**
 * 운영자 추가·수정 폼. 모달 안에서 쓴다.
 * 추가할 때만 아이디와 임시 비밀번호를 넣고, 최고 관리자는 권한과 사용 여부를 바꿀 수 없다.
 */
export default function OperatorAccountForm({ account, grantable, saving, error, onSubmit, onCancel }: {
  /** 없으면 새 운영자 추가 */
  account?: OperatorAccount
  /** 내가 줄 수 있는 권한. 나머지는 체크를 바꿀 수 없다 */
  grantable: OperatorPermission[]
  saving: boolean
  error: string
  onSubmit: (value: AccountFormValue) => void
  onCancel: () => void
}) {
  const creating = !account
  const superAdmin = account?.superAdmin ?? false
  // 권한과 사용 여부를 바꿀 수 있는지. 같은 운영자 관리 권한끼리나 내 계정은 정보만 고친다.
  const canChangeAccess = creating || (account?.access.changeAccess ?? false)
  const [loginId, setLoginId] = useState('')
  const [name, setName] = useState(account?.name ?? '')
  const [profile, setProfile] = useState<OperatorProfile>(account?.profile ?? emptyProfile)
  const [permissions, setPermissions] = useState<OperatorPermission[]>(account?.permissions ?? [])
  const [active, setActive] = useState(account?.active ?? true)
  const [password, setPassword] = useState(() => temporaryPassword())
  const [copied, setCopied] = useState<'done' | 'failed' | null>(null)
  const passwordInput = useRef<HTMLInputElement>(null)
  const copiedTimer = useRef<number | undefined>(undefined)

  useEffect(() => () => window.clearTimeout(copiedTimer.current), [])

  /** 임시 비밀번호를 클립보드에 담는다. 못 담으면 칸을 전체 선택해서 ⌘C로 복사할 수 있게 한다. */
  async function copyPassword() {
    window.clearTimeout(copiedTimer.current)
    try {
      await navigator.clipboard.writeText(password)
      setCopied('done')
    } catch {
      passwordInput.current?.select()
      setCopied('failed')
    }
    copiedTimer.current = window.setTimeout(() => setCopied(null), 2000)
  }

  function edit(change: Partial<OperatorProfile>) {
    setProfile((previous) => ({ ...previous, ...change }))
  }

  function submit(event: SubmitEvent) {
    event.preventDefault()
    const clean = (value: string | null) => value?.trim() || null
    onSubmit({
      loginId: loginId.trim(),
      name: name.trim(),
      profile: {
        email: clean(profile.email), phone: clean(profile.phone), department: clean(profile.department),
        jobGrade: clean(profile.jobGrade), jobTitle: clean(profile.jobTitle),
      },
      permissions, active, temporaryPassword: password,
    })
  }

  return (
    <form className={styles.form} onSubmit={submit}>
      <div className={styles.grid}>
        {creating ? (
          <Field label="아이디" hint="영문·숫자·. _ - 3~30자. 만든 뒤에는 바꿀 수 없어요." required>
            <input value={loginId} onChange={(event) => setLoginId(event.target.value)} required maxLength={30}
              pattern="[A-Za-z0-9][A-Za-z0-9._\-]{2,29}" autoCapitalize="none" spellCheck={false} autoComplete="off" />
          </Field>
        ) : (
          <Field label="아이디">
            <input value={account.loginId} readOnly />
          </Field>
        )}
        <Field label="이름" required>
          <input value={name} onChange={(event) => setName(event.target.value)} required maxLength={40}
            autoComplete="off" />
        </Field>
        <Field label="부서" hint="예: 운영팀">
          <input value={profile.department ?? ''} onChange={(event) => edit({ department: event.target.value })}
            maxLength={40} />
        </Field>
        <div className={styles.pair}>
          <Field label="직급" hint="예: 대리">
            <input value={profile.jobGrade ?? ''} onChange={(event) => edit({ jobGrade: event.target.value })}
              maxLength={30} />
          </Field>
          <Field label="직책" hint="예: 팀장">
            <input value={profile.jobTitle ?? ''} onChange={(event) => edit({ jobTitle: event.target.value })}
              maxLength={30} />
          </Field>
        </div>
        <Field label="휴대폰">
          <input type="tel" inputMode="numeric" value={formatPhone(profile.phone)} placeholder="010-0000-0000"
            onChange={(event) => edit({ phone: event.target.value.replace(/\D/g, '').slice(0, 11) })}
            autoComplete="off" />
        </Field>
        <Field label="업무 이메일">
          <input type="email" value={profile.email ?? ''} onChange={(event) => edit({ email: event.target.value })}
            maxLength={254} autoComplete="off" />
        </Field>
      </div>

      <fieldset className={styles.permissions} disabled={superAdmin || !canChangeAccess}>
        <legend>메뉴 권한</legend>
        {superAdmin ? <p>최고 관리자는 모든 메뉴와 운영자 관리를 쓸 수 있어요.</p> : (
          <>
            {operatorPermissions.map((permission) => (
              <label key={permission.code} data-locked={!grantable.includes(permission.code) || undefined}>
                <input type="checkbox" checked={permissions.includes(permission.code)}
                  disabled={!grantable.includes(permission.code)} onChange={(event) =>
                    setPermissions(event.target.checked
                      ? [...permissions, permission.code]
                      : permissions.filter((code) => code !== permission.code))} />
                {permission.label}
              </label>
            ))}
            <p className={styles.permissionNote}>
              {!canChangeAccess
                ? '이 계정은 정보만 고칠 수 있어요. 권한과 사용 여부는 최고 관리자가 바꿔요.'
                : grantable.length < operatorPermissions.length
                  ? '내가 가진 권한만 주거나 뺄 수 있어요. 운영자 관리 권한은 최고 관리자만 줄 수 있어요.'
                  : '운영자 관리 권한을 받으면 일반 운영자를 추가·수정·삭제할 수 있어요.'}
            </p>
          </>
        )}
      </fieldset>

      {creating && (
        <Field label="임시 비밀번호" hint={copied === 'failed'
          ? '자동으로 복사하지 못했어요. 선택된 글자를 ⌘C(Ctrl+C)로 복사해 주세요.'
          : '운영자에게 전달하면 처음 로그인할 때 자기 비밀번호로 바꾸게 돼요.'}>
          <span className={styles.passwordRow}>
            <input ref={passwordInput} value={password} onChange={(event) => {
              setPassword(event.target.value)
              setCopied(null)
            }} required minLength={10} maxLength={128} spellCheck={false} autoComplete="off" />
            <button type="button" onClick={() => void copyPassword()} aria-live="polite">
              {copied === 'done'
                ? <><Check size={14} aria-hidden="true" /> 복사했어요</>
                : <><Copy size={14} aria-hidden="true" /> 복사</>}
            </button>
            <button type="button" onClick={() => {
              setPassword(temporaryPassword())
              setCopied(null)
            }}>
              <RefreshCw size={14} aria-hidden="true" /> 새로 만들기
            </button>
          </span>
        </Field>
      )}

      {!creating && !superAdmin && canChangeAccess && (
        <label className={styles.switch}>
          <input type="checkbox" role="switch" checked={active} onChange={(event) => setActive(event.target.checked)} />
          <span>
            <strong>계정 사용</strong>
            <small>끄면 바로 로그아웃되고 다시 로그인할 수 없어요.</small>
          </span>
        </label>
      )}

      {error && <p className={styles.error} role="alert">{error}</p>}
      <div className={styles.actions}>
        <button type="button" className="cancel-button" onClick={onCancel} disabled={saving}>취소</button>
        <button type="submit" className={styles.primary} disabled={saving}>
          {saving ? '저장 중' : creating ? '운영자 만들기' : '저장'}
        </button>
      </div>
    </form>
  )
}
