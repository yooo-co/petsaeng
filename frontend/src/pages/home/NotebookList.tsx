import { Fragment } from 'react'
import { Link } from 'react-router'
import { localDate } from '../../api/petNotebook'
import type { NotebookEntry, Pet } from '../../api/petNotebook'
import { formatTime } from '../../api/reservations'
import EntryDate from './EntryDate'
import NotebookEntryRow from './NotebookEntryRow'
import type { NotebookItem } from './notebookLists'
import styles from './PetNotebook.module.scss'

/**
 * 다가오는 일정·과거 이력 목록. 줄을 누르면 직접 적은 것은 수정 창이, 확정 예약은 '내 예약'이 열린다.
 * 휴대폰에서는 날짜에 연도가 없어서, 올해가 아닌 해가 시작되는 곳에 '2027년'을 한 번 보여 준다.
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
      {items.map((item, index) => {
        const year = item.at.slice(0, 4)
        const newYear = year !== (index ? items[index - 1].at : today).slice(0, 4)
        return (
          <Fragment key={item.type === 'entry' ? item.entry.id : item.reservation.id}>
            {newYear && <li className={styles.yearRow}>{year}년</li>}
            {item.type === 'entry' ? (
              <NotebookEntryRow entry={item.entry} showPet={showPet} onEdit={onEdit} onChanged={onChanged}
                pet={pets.find(({ id }) => id === item.entry.petId)} />
            ) : (
              <li className={styles.scheduleReservation}>
                <Link className={styles.rowAction} aria-label={`${item.reservation.businessName} 예약 보기`}
                  to={`/reservations?${new URLSearchParams({
                    ...(item.reservation.petId && { pet: item.reservation.petId }),
                    ...(item.at.slice(0, 10) < today && { view: 'past' }),
                  })}`} />
                <EntryDate date={item.reservation.startsAt.slice(0, 10)} />
                <div>
                  <strong>{item.reservation.businessName}
                    {item.at.slice(0, 10) < today && <span className={styles.reservationTag}>지난 예약</span>}
                  </strong>
                  <small>{[formatTime(item.reservation.startsAt), showPet && item.reservation.petName,
                    item.reservation.serviceName].filter(Boolean).join(' · ')}</small>
                </div>
              </li>
            )}
          </Fragment>
        )
      })}
    </ul>
  )
}
