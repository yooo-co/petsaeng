import { useState } from 'react'
import { useNavigate } from 'react-router'
import { Check, Hospital } from 'lucide-react'
import { apiError } from '../../api/http'
import { addDays, categoryLabels, completeEntry, localDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import EntryDate from './EntryDate'
import styles from './PetNotebook.module.scss'

const failed = '기록으로 바꾸지 못했어요. 다시 시도해 주세요.'

/** 병원이 기록을 보내거나 고친 지 사흘 안이면 '새 기록'으로 알린다. */
const isNew = (entry: NotebookEntry) =>
  !!entry.writtenBy && !!entry.writtenAt && Date.now() - Date.parse(entry.writtenAt) < 3 * 24 * 60 * 60 * 1000

/**
 * 수첩의 기록·일정 한 줄. 그 반려동물을 관리할 수 있으면(주인, 관리 권한이 있는 가족) 누가 적었든 고치고 지울 수 있다.
 * 줄을 누르면 수정 창이 열린다. 병원이 남긴 방문 기록은 고치거나 지울 수 없어서 눌리지 않는다.
 * 오늘이거나 지난 일정은 '했어요'를 누르면 기록으로 바뀐다. 날짜가 지났으면 했는지 묻는다.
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
  const canEdit = canManage && !entry.writtenBy
  const overdue = entry.kind === 'schedule' && entry.date < localDate()
  const canComplete = canManage && entry.kind === 'schedule' && entry.date <= localDate()

  const question = !overdue ? '오늘 하셨나요?'
    : entry.date === addDays(localDate(), -1) ? '어제 하셨나요?' : '날짜가 지났어요. 하셨나요?'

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
    <li>
      {canEdit && (
        <button type="button" className={styles.rowAction} aria-label={`${entry.title} 수정`} onClick={() => onEdit(entry)} />
      )}
      <EntryDate date={entry.date} />
      <div>
        <strong>{entry.title}{isNew(entry) && <span className={styles.newTag}>새 기록</span>}</strong>
        <small>{showPet && pet && `${pet.name} · `}{categoryLabels[entry.category]}</small>
        {entry.writtenBy && (
          <span className={styles.writtenBy}>
            <Hospital size={14} aria-hidden="true" /> {entry.writtenBy}<span className="sr-only">에서 남긴 기록</span>
          </span>
        )}
        {entry.notes && <p>{entry.notes}</p>}
        {overdue && !canComplete && <p className={styles.overdue}>날짜가 지났어요.</p>}
        {entry.careGuide && (
          <div className={styles.careGuide}><strong>집에서 주의할 점</strong><p>{entry.careGuide}</p></div>
        )}
        {canComplete && (
          <div className={styles.ask}>
            <span className={overdue ? styles.overdue : undefined}>{question}</span>
            <button type="button" className={styles.complete} disabled={busy} aria-label={`${entry.title} 했어요`}
              onClick={() => void complete()}>
              <Check size={15} aria-hidden="true" /> 했어요
            </button>
          </div>
        )}
        {error && <p className={styles.error} role="alert">{error}</p>}
      </div>
    </li>
  )
}
