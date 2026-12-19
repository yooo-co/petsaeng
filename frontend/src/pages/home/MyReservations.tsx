import { Link } from 'react-router'
import { CalendarCheck } from 'lucide-react'
import { koreanNow } from '../../api/reservations'
import GuardianReservationItem from './GuardianReservationItem'
import useMyReservations from './useMyReservations'
import styles from './PetNotebook.module.scss'

/** 홈에 보여 줄 다가오는 예약 수 */
const shown = 3

/**
 * 보호자 홈의 '내 예약': 다가오는 예약 몇 건과 그 상태(확인 중·확정·거절)를 보여 준다.
 * 지난 예약과 거절·취소한 예약은 '전체 보기'(/reservations)에서 본다.
 */
export default function MyReservations({ onChanged }: { onChanged?: () => void }) {
  const { items, error, replace: replaceItem } = useMyReservations()
  const replace = (changed: Parameters<typeof replaceItem>[0]) => {
    replaceItem(changed)
    onChanged?.()
  }
  const now = koreanNow()
  const upcoming = items?.filter((item) => item.startsAt >= now) ?? []

  return (
    <section className={styles.panel} aria-labelledby="my-reservations">
      <div className={styles.sectionHeading}>
        <h2 id="my-reservations"><CalendarCheck size={19} aria-hidden="true" /> 내 예약</h2>
        <Link className={styles.sectionLink} to="/places">병원 찾아 예약하기</Link>
      </div>
      {error && <p className={styles.error} role="alert">{error}</p>}
      {!items ? !error && <p className={styles.muted} role="status">불러오는 중이에요.</p>
        : upcoming.length === 0 ? (
          <p className={styles.muted}>
            {items.length ? '다가오는 예약이 없어요.'
              : '아직 요청한 예약이 없어요. 업체 찾기에서 펫생 인증 병원에 예약을 요청할 수 있어요.'}
          </p>
        ) : (
          <ul className={styles.reservations}>
            {upcoming.slice(0, shown).map((item) => (
              <GuardianReservationItem key={item.id} reservation={item} onChanged={replace} />
            ))}
          </ul>
        )}
      {!!items?.length && (
        <Link className={styles.moreLink} to="/reservations">
          전체 예약 보기{upcoming.length > shown && ` (다가오는 예약 ${upcoming.length}건)`}
        </Link>
      )}
    </section>
  )
}
