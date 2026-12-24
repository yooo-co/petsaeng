import { formatDate, localDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import { formatTime } from '../../api/reservations'
import NotebookEntryRow from './NotebookEntryRow'
import type { NotebookItem } from './notebookLists'
import styles from './PetNotebook.module.scss'

/**
 * 다가오는 일정·과거 이력 목록. 확정 예약은 '내 예약'에서 바꾸므로 여기서는 보여 주기만 한다.
 * showPet: 여러 반려동물이 섞인 목록에서 반려동물 이름을 함께 보여 준다.
 */
export default function NotebookList({ items, pets, showPet = false, onEdit, onChanged }: {
  items: NotebookItem[]
  pets: Pet[]
  showPet?: boolean
  onEdit: (entry: NotebookEntry) => void
  onChanged: (entry: NotebookEntry) => void
}) {
  const today = localDate()
  return (
    <ul className={styles.entries}>
      {items.map((item) => item.type === 'entry' ? (
        <NotebookEntryRow key={item.entry.id} entry={item.entry} showPet={showPet} onEdit={onEdit} onChanged={onChanged}
          pet={pets.find(({ id }) => id === item.entry.petId)} />
      ) : (
        <li key={item.reservation.id} className={styles.scheduleReservation}>
          <time dateTime={item.reservation.startsAt}>{formatDate(item.reservation.startsAt.slice(0, 10))}</time>
          <div>
            <strong>{item.reservation.businessName}
              {item.at.slice(0, 10) < today ? <span className={styles.reservationTag} data-past>지난 예약</span>
                : <span className={styles.reservationTag}>예약 확정</span>}
            </strong>
            <small>{[formatTime(item.reservation.startsAt), showPet && item.reservation.petName,
              item.reservation.serviceName].filter(Boolean).join(' · ')}</small>
          </div>
        </li>
      ))}
    </ul>
  )
}
