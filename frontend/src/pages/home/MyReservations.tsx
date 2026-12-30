import { Link } from 'react-router'
import { CalendarCheck, ChevronRight } from 'lucide-react'
import { type Reservation, isActive, isLapsed, isRefused, koreanNow } from '../../api/reservations'
import GuardianReservationItem from './GuardianReservationItem'
import useMyReservations from './useMyReservations'
import styles from './PetNotebook.module.scss'

/** 홈에 보여 줄 다가오는 예약 수 */
const shown = 3

/**
 * 보호자 홈의 '내 예약': 다가오는 예약 몇 건과 그 상태(확인 중·확정·거절)를 보여 준다.
 * 확정되지 않은 채 시각이 지난 예약은 모르고 넘어가지 않게 며칠 동안 맨 위에 남긴다.
 * 수첩에서 고른 반려동물(pet)이 있으면 그 반려동물로 한 예약만 보여 준다.
 * 지난 예약과 거절·취소한 예약은 '전체 보기'(/reservations)에서 본다.
 */
export default function MyReservations({ pet, onChanged }: {
  pet?: { id: string; name: string }
  onChanged?: () => void
}) {
  const { items, error, replace: replaceItem } = useMyReservations()
  const replace = (changed: Parameters<typeof replaceItem>[0]) => {
    replaceItem(changed)
    onChanged?.()
  }
  const now = koreanNow()
  const mine = pet ? items?.filter((item) => item.petId === pet.id) : items
  // 수첩에는 다가오는 예약만. 병원이 거절·취소한 것은 알 수 있게 남기고, 같은 병원에 다시 예약했으면 뺀다.
  // 내가 취소한 것은 전체 예약의 거절·취소에서 본다.
  const rebooked = (refused: Reservation) => mine?.some((item) => isActive(item, now) && item.petId === refused.petId
    && item.placeId === refused.placeId && item.createdAt > refused.createdAt)
  const upcoming = mine?.filter((item) => isActive(item, now) || isRefused(item, now) && !rebooked(item)) ?? []
  // 확정되지 않은 채 지난 예약. 지난 뒤에 같은 병원에 다시 예약했으면(그 예약이 어떻게 됐든) 뺀다.
  const rebookedAfter = (lapsed: Reservation) => mine?.some((item) => item.petId === lapsed.petId
    && (item.petId || item.petName === lapsed.petName) && item.placeId === lapsed.placeId
    && Date.parse(item.createdAt) > Date.parse(`${lapsed.startsAt}+09:00`))
  const lapsed = mine?.filter((item) => isLapsed(item, now) && !rebookedAfter(item)) ?? []

  return (
    <section className={styles.panel} aria-labelledby="my-reservations">
      <div className={styles.sectionHeading}>
        <h2 id="my-reservations"><CalendarCheck size={19} aria-hidden="true" /> 내 예약</h2>
        {!!items?.length && (
          <Link className={styles.moreLink} to={pet ? `/reservations?pet=${pet.id}` : '/reservations'}>
            전체 예약 보기{upcoming.length > shown && ` (${upcoming.length})`}
            <ChevronRight size={16} aria-hidden="true" />
          </Link>
        )}
      </div>
      {error && <p className={styles.error} role="alert">{error}</p>}
      {!items ? !error && <p className={styles.muted} role="status">불러오는 중이에요.</p>
        : upcoming.length + lapsed.length === 0 ? (
          <p className={styles.muted}>
            {pet ? `${pet.name}의 다가오는 예약이 없어요.`
              : items.length ? '다가오는 예약이 없어요.'
              : '아직 요청한 예약이 없어요. 업체 찾기에서 펫생 인증 병원에 예약을 요청할 수 있어요.'}
          </p>
        ) : (
          <ul className={styles.reservations}>
            {[...lapsed, ...upcoming.slice(0, shown)].map((item) => (
              <GuardianReservationItem key={item.id} reservation={item} onChanged={replace} />
            ))}
          </ul>
        )}
    </section>
  )
}
