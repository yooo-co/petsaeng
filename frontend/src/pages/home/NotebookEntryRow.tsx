import { useState } from 'react'
import { useNavigate } from 'react-router'
import { categoryLabels, deleteEntry, formatDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import NotebookForm from './NotebookForm'
import styles from './PetNotebook.module.scss'

/**
 * 수첩의 기록·일정 한 줄. 그 반려동물을 관리할 수 있으면(주인, 관리 권한이 있는 가족) 누가 적었든 고치고 지울 수 있다.
 * showPet: 여러 반려동물이 섞인 목록(다가오는 일정)에서 반려동물 이름을 함께 보여 준다.
 */
export default function NotebookEntryRow({ entry, pet, showPet = false, onSaved, onDeleted }: {
  entry: NotebookEntry
  pet: Pet | undefined
  showPet?: boolean
  onSaved: (entry: NotebookEntry) => void
  onDeleted: (id: string) => void
}) {
  const navigate = useNavigate()
  const [editing, setEditing] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState('')
  const canManage = !!pet?.canManagePet

  async function remove() {
    setDeleting(true)
    setError('')
    try {
      const response = await deleteEntry(entry.id)
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok && response.status !== 404) throw new Error()
      onDeleted(entry.id)
    } catch {
      setError('지우지 못했어요. 다시 시도해 주세요.')
      setDeleting(false)
    }
  }

  if (editing && pet) {
    return (
      <li className={styles.entryEditing}>
        <NotebookForm mode={entry.kind} pet={pet} entry={entry} close={() => setEditing(false)}
          onPet={() => {}} onEntry={(saved) => {
            onSaved(saved)
            setEditing(false)
          }} />
      </li>
    )
  }

  return (
    <li>
      <time dateTime={entry.date}>{formatDate(entry.date)}</time>
      <div>
        <strong>{entry.title}</strong>
        <small>{showPet && pet && `${pet.name} · `}{categoryLabels[entry.category]}</small>
        {entry.notes && <p>{entry.notes}</p>}
        {error && <p className={styles.error} role="alert">{error}</p>}
        {canManage && (confirming ? (
          <span className={styles.entryConfirm}>
            {entry.kind === 'schedule' ? '일정' : '기록'}을 지울까요?
            <button type="button" onClick={() => setConfirming(false)} disabled={deleting}>아니요</button>
            <button type="button" className={styles.dangerButton} onClick={() => void remove()} disabled={deleting}>
              {deleting ? '지우는 중' : '지우기'}
            </button>
          </span>
        ) : (
          <span className={styles.entryActions}>
            <button type="button" onClick={() => setEditing(true)}>수정</button>
            <button type="button" className={styles.textDanger} onClick={() => setConfirming(true)}>삭제</button>
          </span>
        ))}
      </div>
    </li>
  )
}
