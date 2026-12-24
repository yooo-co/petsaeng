import { formatDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import { formatTime } from '../../api/reservations'
import NotebookEntryRow from './NotebookEntryRow'
import type { UpcomingItem } from './notebookLists'
import styles from './PetNotebook.module.scss'

/** 다가오는 일정 목록. 확정 예약은 '내 예약'에서 바꾸므로 여기서는 보여 주기만 한다. */
export default function UpcomingList({ items, pets, onEdit }: {
  items: UpcomingItem[]
  pets: Pet[]
  onEdit: (entry: NotebookEntry) => void
}) {
  return (
    <ul className={styles.entries}>
      {items.map((item) => item.type === 'entry' ? (
        <NotebookEntryRow key={item.entry.id} entry={item.entry} showPet onEdit={onEdit}
          pet={pets.find(({ id }) => id === item.entry.petId)} />
      ) : (
        <li key={item.reservation.id} className={styles.scheduleReservation}>
          <time dateTime={item.reservation.startsAt}>{formatDate(item.reservation.startsAt.slice(0, 10))}</time>
          <div>
            <strong>{item.reservation.businessName}<span className={styles.reservationTag}>예약 확정</span></strong>
            <small>{[formatTime(item.reservation.startsAt), item.reservation.petName,
              item.reservation.serviceName].filter(Boolean).join(' · ')}</small>
          </div>
        </li>
      ))}
    </ul>
  )
}
