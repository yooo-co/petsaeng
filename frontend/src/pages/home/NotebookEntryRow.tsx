import { useState } from 'react'
import { useNavigate } from 'react-router'
import { Check, Ellipsis, Hospital, SquarePen } from 'lucide-react'
import { apiError } from '../../api/http'
import { categoryLabels, completeEntry, formatDate, localDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'

const failed = '기록으로 바꾸지 못했어요. 다시 시도해 주세요.'

/** 병원이 기록을 보내거나 고친 지 사흘 안이면 '새 기록'으로 알린다. */
const isNew = (entry: NotebookEntry) =>
  !!entry.writtenBy && !!entry.writtenAt && Date.now() - Date.parse(entry.writtenAt) < 3 * 24 * 60 * 60 * 1000

/**
 * 수첩의 기록·일정 한 줄. 그 반려동물을 관리할 수 있으면(주인, 관리 권한이 있는 가족) 누가 적었든 고치고 지울 수 있다.
 * 병원이 남긴 방문 기록은 고칠 수 없고 지울 수만 있다.
 * 오늘이거나 지난 일정은 '했어요'를 누르면 기록으로 바뀐다.
 * showPet: 여러 반려동물이 섞인 목록에서 반려동물 이름을 함께 보여 준다.
 */
export default function NotebookEntryRow({ entry, pet, showPet = false, onEdit, onChanged }: {
  entry: NotebookEntry
  pet: Pet | undefined
  showPet?: boolean
  onEdit: (entry: NotebookEntry) => void
  onChanged: (entry: NotebookEntry) => void
}) {
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const canManage = !!pet?.canManagePet
  const canComplete = canManage && entry.kind === 'schedule' && entry.date <= localDate()

  async function complete() {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      const response = await completeEntry(entry.id)
      if (response.status === 401) {
        navigate('/', { replace: true })
        return
      }
      if (!response.ok) {
        setError((await apiError(response, failed)).message)
        return
      }
      onChanged(await response.json())
    } catch {
      setError(failed)
    } finally {
      setBusy(false)
    }
  }

  return (
    <li className={canManage ? styles.entryRow : undefined}>
      <time dateTime={entry.date}>{formatDate(entry.date)}</time>
      <div>
        <strong>{entry.title}{isNew(entry) && <span className={styles.newTag}>새 기록</span>}</strong>
        <small>{showPet && pet && `${pet.name} · `}{categoryLabels[entry.category]}</small>
        {entry.writtenBy && (
          <span className={styles.writtenBy}>
            <Hospital size={14} aria-hidden="true" /> {entry.writtenBy}<span className="sr-only">에서 남긴 기록</span>
          </span>
        )}
        {entry.notes && <p>{entry.notes}</p>}
        {entry.careGuide && (
          <div className={styles.careGuide}><strong>집에서 주의할 점</strong><p>{entry.careGuide}</p></div>
        )}
        {canComplete && (
          <button type="button" className={styles.complete} disabled={busy} aria-label={`${entry.title} 했어요`}
            onClick={() => void complete()}>
            <Check size={15} aria-hidden="true" /> 했어요
          </button>
        )}
        {error && <p className={styles.error} role="alert">{error}</p>}
      </div>
      {canManage && (
        <button type="button" className={styles.editIcon} aria-label={`${entry.title} ${entry.writtenBy ? '기록 지우기' : '수정'}`}
          onClick={() => onEdit(entry)}>
          {entry.writtenBy ? <Ellipsis size={18} aria-hidden="true" /> : <SquarePen size={17} aria-hidden="true" />}
        </button>
      )}
    </li>
  )
}
