import { useNavigate } from 'react-router'
import { useEffect, useState } from 'react'
import { notebookEndpoint, postNotebook } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'
import { apiFetch } from '../../api/http'
import Select from '../../components/Select'

type FamilyMember = {
  id: string
  name: string
  email: string
  canManagePet: boolean
}

const permissionOptions = [
  { value: 'read', label: '읽기' },
  { value: 'edit', label: '반려동물 관리' },
]

/** 모달 안에 들어가는 가족 초대·권한 */
export default function PetFamilySharing({ petId, close, onPermissionChanged }: {
  petId: string
  close: () => void
  onPermissionChanged: () => void
}) {
  const navigate = useNavigate()
  const [members, setMembers] = useState<FamilyMember[] | null>(null)
  const [permission, setPermission] = useState('read')
  const [inviting, setInviting] = useState(false)
  const [updating, setUpdating] = useState(false)
  const [link, setLink] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      try {
        const response = await apiFetch(`${notebookEndpoint}/pets/${petId}/family`, {
          signal: controller.signal, cache: 'no-store',
        })
        if (response.status === 401) {
          navigate('/', { replace: true })
          return
        }
        if (!response.ok) throw new Error()
        const items: FamilyMember[] = await response.json()
        if (!controller.signal.aborted) setMembers(items)
      } catch {
        if (!controller.signal.aborted) setError('공유 중인 가족을 불러오지 못했어요.')
      }
    }
    void load()
    return () => controller.abort()
  }, [petId, navigate])

  async function createInvite() {
    setInviting(true)
    setMessage('')
    setError('')
    try {
      const response = await postNotebook(`/pets/${petId}/family-invites`, { canManagePet: permission === 'edit' })
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) throw new Error()
      const { token }: { token: string } = await response.json()
      setLink(`${window.location.origin}/family-invite#${token}`)
    } catch {
      setError('초대 링크를 만들지 못했어요. 다시 시도해 주세요.')
    } finally {
      setInviting(false)
    }
  }

  async function copyInvite() {
    try {
      await navigator.clipboard.writeText(link)
      setMessage('링크를 복사했어요.')
    } catch {
      setError('자동으로 복사하지 못했어요. 초대 링크를 직접 복사해 주세요.')
    }
  }

  async function changePermission(id: string, canManagePet: boolean) {
    setUpdating(true)
    setMessage('')
    setError('')
    try {
      const response = await postNotebook(`/pets/${petId}/family/${id}/permission`, { canManagePet })
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) throw new Error()
      setMembers((previous) => previous?.map((member) => member.id === id ? { ...member, canManagePet } : member) ?? null)
      setMessage('가족 권한을 저장했어요.')
      onPermissionChanged()
    } catch {
      setError('가족 권한을 저장하지 못했어요. 다시 시도해 주세요.')
    } finally {
      setUpdating(false)
    }
  }

  return (
    <div className={styles.familySharing}>
      <div className={styles.inviteBox}>
        <label>초대 권한<Select options={permissionOptions} value={permission} disabled={inviting} onChange={(value) => {
          setPermission(value)
          setLink('')
          setMessage('')
        }} /></label>
        <button type="button" disabled={inviting} onClick={createInvite}>
          {inviting ? '링크 만드는 중' : '초대 링크 만들기'}
        </button>
      </div>
      {link && (
        <div className={styles.inviteBox}>
          <label>가족 초대 링크<input value={link} readOnly onFocus={(event) => event.target.select()} /></label>
          <button type="button" onClick={copyInvite}>링크 복사</button>
          <p>7일 안에 한 명이 수락할 수 있어요.</p>
        </div>
      )}
      {!!members?.length && (
        <>
          <h3>공유 중인 가족</h3>
          <ul className={styles.familyMembers}>
            {members.map((member) => (
              <li key={member.id}>
                <span><strong>{member.name}</strong><small>{member.email}</small></span>
                <Select label={`${member.email} 권한`} options={permissionOptions} disabled={updating}
                  value={member.canManagePet ? 'edit' : 'read'}
                  onChange={(value) => void changePermission(member.id, value === 'edit')} />
              </li>
            ))}
          </ul>
        </>
      )}
      {error && <p className={styles.error} role="alert">{error}</p>}
      {message && <p className={styles.muted} role="status">{message}</p>}
      <div className={styles.buttons}>
        <button type="button" className="cancel-button" onClick={close}>닫기</button>
      </div>
    </div>
  )
}
