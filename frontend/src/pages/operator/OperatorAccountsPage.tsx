import { useEffect, useMemo, useState } from 'react'
import { Copy, KeyRound, Pencil, Search, Trash2, UserPlus } from 'lucide-react'
import {
  type OperatorAccount, createOperatorAccount, deleteOperatorAccount, formatPhone, getOperatorAccounts,
  grantablePermissions, operatorPermissions, resetOperatorPassword, temporaryPassword, updateOperatorAccount,
} from '../../api/operatorAuth'
import Modal from '../../components/Modal'
import Select from '../../components/Select'
import OperatorLayout from './OperatorLayout'
import { useOperator } from './operatorContext'
import OperatorAccountForm, { type AccountFormValue } from './OperatorAccountForm'
import pageStyles from './OperatorPage.module.scss'
import styles from './OperatorAccounts.module.scss'

function formatDateTime(value: string | null) {
  if (!value) return '없음'
  return new Intl.DateTimeFormat('ko-KR', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Asia/Seoul' })
    .format(new Date(value))
}

const statusOptions = [
  { value: 'all', label: '모든 상태' },
  { value: 'active', label: '사용 중' },
  { value: 'inactive', label: '꺼짐' },
  { value: 'pending', label: '비밀번호 변경 대기' },
]

/** 지금 열려 있는 모달 */
type Dialog =
  | { kind: 'create' }
  | { kind: 'edit'; account: OperatorAccount }
  | { kind: 'reset'; account: OperatorAccount }
  | { kind: 'delete'; account: OperatorAccount }
  | { kind: 'issued'; loginId: string; password: string; created: boolean }

function Accounts() {
  const me = useOperator()
  const grantable = me ? grantablePermissions(me) : []
  const [accounts, setAccounts] = useState<OperatorAccount[] | null>(null)
  const [loadError, setLoadError] = useState(false)
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('all')
  const [dialog, setDialog] = useState<Dialog | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [copied, setCopied] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    getOperatorAccounts(controller.signal).then(setAccounts).catch(() => {
      if (!controller.signal.aborted) setLoadError(true)
    })
    return () => controller.abort()
  }, [])

  const shown = useMemo(() => {
    const keyword = search.trim().toLowerCase()
    return (accounts ?? []).filter((account) => {
      if (status === 'active' && !account.active) return false
      if (status === 'inactive' && account.active) return false
      if (status === 'pending' && !account.mustChangePassword) return false
      if (!keyword) return true
      return [account.name, account.loginId, account.profile.department, account.profile.jobGrade,
        account.profile.jobTitle, account.profile.email, account.profile.phone]
        .some((value) => value?.toLowerCase().includes(keyword))
    })
  }, [accounts, search, status])

  function open(next: Dialog) {
    setError('')
    setCopied(false)
    setDialog(next)
  }

  function replace(account: OperatorAccount) {
    setAccounts((previous) => previous && previous.map((item) => item.id === account.id ? account : item))
  }

  async function submit(value: AccountFormValue) {
    if (!dialog || (dialog.kind !== 'create' && dialog.kind !== 'edit')) return
    setSaving(true)
    setError('')
    try {
      if (dialog.kind === 'create') {
        const created = await createOperatorAccount({ loginId: value.loginId, name: value.name, profile: value.profile,
          permissions: value.permissions, temporaryPassword: value.temporaryPassword })
        setAccounts((previous) => previous ? [...previous, created] : [created])
        setNotice('')
        open({ kind: 'issued', loginId: created.loginId, password: value.temporaryPassword, created: true })
      } else {
        const updated = await updateOperatorAccount(dialog.account.id, { name: value.name, profile: value.profile,
          permissions: value.permissions, active: value.active })
        replace(updated)
        setNotice(`${updated.name} 계정을 저장했어요. 로그인해 있어도 바로 반영돼요.`)
        setDialog(null)
      }
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '저장하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  async function reset(account: OperatorAccount) {
    const password = temporaryPassword()
    setSaving(true)
    setError('')
    try {
      replace(await resetOperatorPassword(account.id, password))
      setNotice('')
      open({ kind: 'issued', loginId: account.loginId, password, created: false })
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '임시 비밀번호를 정하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  async function remove(account: OperatorAccount) {
    setSaving(true)
    setError('')
    try {
      await deleteOperatorAccount(account.id)
      setAccounts((previous) => previous && previous.filter((item) => item.id !== account.id))
      setNotice(`${account.name}(${account.loginId}) 계정을 삭제했어요. 로그인해 있었다면 바로 로그아웃돼요.`)
      setDialog(null)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : '삭제하지 못했어요.')
    } finally {
      setSaving(false)
    }
  }

  async function copy(password: string) {
    try {
      await navigator.clipboard.writeText(password)
      setCopied(true)
    } catch {
      setCopied(false)
    }
  }

  const close = () => setDialog(null)

  return (
    <>
      <div className={styles.toolbar}>
        <label className={styles.search}>
          <Search size={16} aria-hidden="true" />
          <input type="search" value={search} onChange={(event) => setSearch(event.target.value)}
            placeholder="이름, 아이디, 부서, 연락처" aria-label="운영자 검색" />
        </label>
        <div className={styles.statusFilter}>
          <Select label="상태" value={status} options={statusOptions} onChange={setStatus} />
        </div>
        <button type="button" className={styles.addButton} onClick={() => open({ kind: 'create' })}>
          <UserPlus size={17} aria-hidden="true" /> 운영자 추가
        </button>
      </div>

      {notice && <p className={pageStyles.notice} role="status">{notice}</p>}

      <section className={pageStyles.panel} aria-labelledby="accounts-title">
        <h2 id="accounts-title" className={styles.tableTitle}>
          운영자 목록 {accounts && <small>{shown.length}/{accounts.length}명</small>}
        </h2>
        {loadError && <p role="alert" className={pageStyles.empty}>운영자 목록을 불러오지 못했어요.</p>}
        {!accounts && !loadError && <p role="status" className={pageStyles.empty}>불러오는 중이에요.</p>}
        {accounts && (shown.length ? (
          <div className={styles.tableScroll}>
            <table className={styles.table}>
              <thead>
                <tr>
                  <th scope="col">이름</th>
                  <th scope="col">부서</th>
                  <th scope="col">직급·직책</th>
                  <th scope="col">연락처</th>
                  <th scope="col">권한</th>
                  <th scope="col">상태</th>
                  <th scope="col">마지막 로그인</th>
                  <th scope="col"><span className={styles.visuallyHidden}>관리</span></th>
                </tr>
              </thead>
              <tbody>
                {shown.map((account) => (
                  <tr key={account.id} data-inactive={!account.active || undefined}>
                    <td>
                      <strong>{account.name}</strong>
                      <span className={styles.loginId}>{account.loginId}</span>
                    </td>
                    <td>{account.profile.department ?? '—'}</td>
                    <td>{[account.profile.jobGrade, account.profile.jobTitle].filter(Boolean).join(' · ') || '—'}</td>
                    <td className={styles.contact}>
                      {account.profile.phone && <span>{formatPhone(account.profile.phone)}</span>}
                      {account.profile.email && <span>{account.profile.email}</span>}
                      {!account.profile.phone && !account.profile.email && '—'}
                    </td>
                    <td className={styles.permissionCell}>
                      {account.superAdmin ? <span className={pageStyles.badge} data-status="approved">최고 관리자</span>
                        : account.permissions.length
                          ? operatorPermissions.filter((item) => account.permissions.includes(item.code))
                            .map((item) => <span key={item.code} className={styles.permissionTag}>{item.label}</span>)
                          : <span className={styles.muted}>없음</span>}
                    </td>
                    <td>
                      {!account.active ? <span className={pageStyles.badge} data-status="canceled">꺼짐</span>
                        : account.mustChangePassword ? <span className={pageStyles.badge}>비밀번호 변경 대기</span>
                          : <span className={styles.activeDot}>사용 중</span>}
                    </td>
                    <td className={styles.muted}>{formatDateTime(account.lastLoginAt)}</td>
                    <td className={styles.rowActions}>
                      {account.access.editProfile && (
                        <button type="button" onClick={() => open({ kind: 'edit', account })} aria-label={`${account.name} 수정`}>
                          <Pencil size={14} aria-hidden="true" /> 수정
                        </button>
                      )}
                      {account.access.resetPassword && (
                        <button type="button" onClick={() => open({ kind: 'reset', account })}
                          aria-label={`${account.name} 임시 비밀번호 발급`}>
                          <KeyRound size={14} aria-hidden="true" /> 비밀번호
                        </button>
                      )}
                      {account.access.delete && (
                        <button type="button" className={styles.deleteButton}
                          onClick={() => open({ kind: 'delete', account })} aria-label={`${account.name} 삭제`}>
                          <Trash2 size={14} aria-hidden="true" /> 삭제
                        </button>
                      )}
                      {account.id === me?.id && <span className={styles.me}>나</span>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : <p className={pageStyles.empty}>조건에 맞는 운영자가 없어요.</p>)}
      </section>

      <Modal open={dialog?.kind === 'create'} title="운영자 추가" onClose={close} dismissible={!saving} size="wide">
        <OperatorAccountForm grantable={grantable} saving={saving} error={error}
          onSubmit={(value) => void submit(value)} onCancel={close} />
      </Modal>
      <Modal open={dialog?.kind === 'edit'} title="운영자 정보 수정" onClose={close} dismissible={!saving} size="wide">
        {dialog?.kind === 'edit' && (
          <OperatorAccountForm key={dialog.account.id} account={dialog.account} grantable={grantable}
            saving={saving} error={error}
            onSubmit={(value) => void submit(value)} onCancel={close} />
        )}
      </Modal>
      <Modal open={dialog?.kind === 'reset'} title="임시 비밀번호 발급" onClose={close} dismissible={!saving}>
        {dialog?.kind === 'reset' && (
          <div className={styles.confirm}>
            <p>
              <strong>{dialog.account.name}</strong>({dialog.account.loginId})의 임시 비밀번호를 새로 만들까요?
              지금 쓰는 비밀번호는 더 이상 쓸 수 없고, 다음 로그인 때 비밀번호를 바꿔야 해요.
            </p>
            {error && <p className={styles.error} role="alert">{error}</p>}
            <div className={styles.actions}>
              <button type="button" className="cancel-button" onClick={close} disabled={saving}>취소</button>
              <button type="button" className={styles.primary} onClick={() => void reset(dialog.account)} disabled={saving}>
                {saving ? '만드는 중' : '발급하기'}
              </button>
            </div>
          </div>
        )}
      </Modal>
      <Modal open={dialog?.kind === 'delete'} title="운영자 삭제" onClose={close} dismissible={!saving}>
        {dialog?.kind === 'delete' && (
          <div className={styles.confirm}>
            <p>
              <strong>{dialog.account.name}</strong>({dialog.account.loginId}) 계정을 삭제할까요?
              목록에서 사라지고 바로 로그아웃되며 다시 로그인할 수 없어요.
              그동안 한 업체 심사·운영 정보 기록은 남고, 이 아이디는 다시 쓸 수 없어요.
            </p>
            {error && <p className={styles.error} role="alert">{error}</p>}
            <div className={styles.actions}>
              <button type="button" className="cancel-button" onClick={close} disabled={saving}>취소</button>
              <button type="button" className={`${styles.primary} ${styles.danger}`}
                onClick={() => void remove(dialog.account)} disabled={saving}>
                {saving ? '삭제 중' : '삭제하기'}
              </button>
            </div>
          </div>
        )}
      </Modal>
      <Modal open={dialog?.kind === 'issued'} title={dialog?.kind === 'issued' && dialog.created ? '운영자를 만들었어요' : '임시 비밀번호를 만들었어요'}
        onClose={close}>
        {dialog?.kind === 'issued' && (
          <div className={styles.confirm}>
            <p>아래 아이디와 임시 비밀번호를 운영자에게 안전한 방법으로 전달해 주세요. <strong>이 창을 닫으면 다시 볼 수 없어요.</strong></p>
            <dl className={styles.credentials}>
              <div><dt>아이디</dt><dd><code>{dialog.loginId}</code></dd></div>
              <div><dt>임시 비밀번호</dt><dd><code>{dialog.password}</code></dd></div>
            </dl>
            <div className={styles.actions}>
              <button type="button" onClick={() => void copy(dialog.password)}>
                <Copy size={14} aria-hidden="true" /> {copied ? '복사했어요' : '비밀번호 복사'}
              </button>
              <button type="button" className={styles.primary} onClick={close}>확인</button>
            </div>
          </div>
        )}
      </Modal>
    </>
  )
}

export function Component() {
  return (
    <OperatorLayout title="운영자 계정" requires="operator_admin">
      <Accounts />
    </OperatorLayout>
  )
}
