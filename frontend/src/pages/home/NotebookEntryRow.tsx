import { SquarePen } from 'lucide-react'
import { categoryLabels, formatDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import styles from './PetNotebook.module.scss'

/**
 * 수첩의 기록·일정 한 줄. 그 반려동물을 관리할 수 있으면(주인, 관리 권한이 있는 가족) 누가 적었든 고치고 지울 수 있다.
 * showPet: 여러 반려동물이 섞인 목록(다가오는 일정)에서 반려동물 이름을 함께 보여 준다.
 */
export default function NotebookEntryRow({ entry, pet, showPet = false, onEdit }: {
  entry: NotebookEntry
  pet: Pet | undefined
  showPet?: boolean
  onEdit: (entry: NotebookEntry) => void
}) {
  const canManage = !!pet?.canManagePet
  return (
    <li className={canManage ? styles.entryRow : undefined}>
      <time dateTime={entry.date}>{formatDate(entry.date)}</time>
      <div>
        <strong>{entry.title}</strong>
        <small>{showPet && pet && `${pet.name} · `}{categoryLabels[entry.category]}</small>
        {entry.notes && <p>{entry.notes}</p>}
      </div>
      {canManage && (
        <button type="button" className={styles.editIcon} aria-label={`${entry.title} 수정`}
          onClick={() => onEdit(entry)}>
          <SquarePen size={17} aria-hidden="true" />
        </button>
      )}
    </li>
  )
}
